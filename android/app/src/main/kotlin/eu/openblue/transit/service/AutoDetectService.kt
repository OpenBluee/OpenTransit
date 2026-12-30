package eu.openblue.transit.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import eu.openblue.transit.MainActivity
import eu.openblue.transit.R
import eu.openblue.transit.data.OfflineTimetableEngine
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.TripMatchCandidate
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class AutoDetectUiState(
    val isRunning: Boolean = false,
    val statusText: String = trStatic("Vypnuto", "Off"),
    val pendingCandidate: TripMatchCandidate? = null,
    val exitPickerCandidate: TripMatchCandidate? = null
)

object AutoDetectController {
    private val _state = MutableStateFlow(AutoDetectUiState())
    val state: StateFlow<AutoDetectUiState> = _state.asStateFlow()

    fun isPersistedEnabled(context: Context): Boolean =
        context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
            .getBoolean("auto_detect_enabled", false)

    fun restoreIfEnabled(context: Context) {
        if (_state.value.isRunning) return
        if (!isPersistedEnabled(context)) return
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return
        runCatching { start(context) }
    }

    fun start(context: Context) {
        context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("auto_detect_enabled", true).apply()
        val intent = Intent(context, AutoDetectService::class.java).apply {
            action = AutoDetectService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        AppLang.init(context)
        context.getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
            .edit().putBoolean("auto_detect_enabled", false).apply()
        val intent = Intent(context, AutoDetectService::class.java).apply {
            action = AutoDetectService.ACTION_STOP
        }
        context.startService(intent)
        _state.value = AutoDetectUiState(isRunning = false, statusText = trStatic("Vypnuto", "Off"), pendingCandidate = null)
    }

    fun openExitStopPicker(context: Context) {
        val cand = _state.value.pendingCandidate ?: _state.value.exitPickerCandidate ?: return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.cancel(AutoDetectService.NOTIF_PROMPT_ID)
        _state.value = _state.value.copy(
            exitPickerCandidate = cand
        )
    }

    fun closeExitStopPicker() {
        _state.value = _state.value.copy(exitPickerCandidate = null)
    }

    fun confirmCandidateWithExitStop(context: Context, exitStopPosition: Int? = null) {
        AppLang.init(context)
        val cand = _state.value.exitPickerCandidate ?: _state.value.pendingCandidate ?: return
        val payload = buildTrackingPayload(cand, exitStopPosition) ?: return
        _state.value = _state.value.copy(
            statusText = trStatic(
                "Sleduji spoj ${cand.line} → ${payload.alightingStop.name}",
                "Tracking ${cand.line} → ${payload.alightingStop.name}"
            ),
            pendingCandidate = null,
            exitPickerCandidate = null
        )
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.cancel(AutoDetectService.NOTIF_PROMPT_ID)
        TripTrackingController.startTracking(context, payload)
    }

    fun confirmCandidate(context: Context) {
        openExitStopPicker(context)
    }

    fun consumePendingCandidate(): TripMatchCandidate? {
        val cand = _state.value.pendingCandidate ?: return null
        _state.value = _state.value.copy(
            statusText = trStatic("Sleduji spoj ${cand.line}", "Tracking ${cand.line}"),
            pendingCandidate = null,
            exitPickerCandidate = null
        )
        return cand
    }

    fun dismissCandidate(context: Context) {
        val intent = Intent(context, AutoDetectService::class.java).apply {
            action = AutoDetectService.ACTION_DISMISS
        }
        context.startService(intent)
    }

    internal fun updateState(state: AutoDetectUiState) {
        _state.value = state
    }

    fun buildTrackingPayload(cand: TripMatchCandidate, exitStopPosition: Int? = null): TrackedTripPayload? {
        val allStops = cand.stops.mapNotNull { s ->
            val ms = parseTimeEpochMs(cand.date, s.time) ?: return@mapNotNull null
            TrackedStop(
                stopIndex = s.index,
                name = s.name,
                timeText = s.time,
                epochMs = ms,
                lat = s.latitude,
                lon = s.longitude,
                platformCode = s.platformCode
            )
        }
        if (allStops.size < 2) return null

        val boardPos = allStops.indexOfFirst { it.stopIndex == cand.boardingStopIndex }
            .let { if (it in 0 until allStops.lastIndex) it else 0 }
        val endPos = if (exitStopPosition != null && exitStopPosition > boardPos && exitStopPosition <= allStops.lastIndex) {
            exitStopPosition
        } else {
            allStops.lastIndex
        }
        val trackedStops = allStops.subList(boardPos, endPos + 1)
        if (trackedStops.size < 2) return null

        val boarding = trackedStops.first()
        val alighting = trackedStops.last()
        val key = "${cand.date}:${cand.tripId}:${boarding.stopIndex}:${alighting.stopIndex}:${boarding.timeText}"
        return TrackedTripPayload(
            trackingKey = key,
            tripId = cand.tripId,
            baseDateStr = cand.date,
            lineLabel = formatCandidateLineLabel(cand),
            headsign = cand.headsign,
            agencyName = cand.agencyName,
            boardingStop = boarding,
            alightingStop = alighting,
            rideStops = trackedStops,
            initialDelaySeconds = cand.liveDelaySeconds,
            startAlreadyBoarded = true
        )
    }

    fun formatCandidateLineLabel(cand: TripMatchCandidate): String {
        val prefix = when (cand.routeType) {
            0, in 900..999 -> "Tram "
            1, in 400..405 -> "Metro "
            2, in 100..199 -> trStatic("Vlak ", "Train ")
            11, 800 -> trStatic("Trolejbus ", "Trolleybus ")
            3, in 200..299, in 700..799 -> "Bus "
            else -> ""
        }
        return if (cand.line.isNotBlank()) "$prefix${cand.line}" else "$prefix${trStatic("Spoj", "Trip")}".trim()
    }

    private fun parseTimeEpochMs(dateStr: String, timeStr: String): Long? {
        val regex = Regex("^(\\d{2}):(\\d{2})(?:\\s*\\(\\+(\\d+)d\\))?$")
        val m = regex.matchEntire(timeStr.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        val extraDays = m.groupValues[3].toIntOrNull() ?: 0
        val baseDate = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr) }.getOrNull() ?: return null
        val cal = Calendar.getInstance().apply {
            time = baseDate
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, extraDays * 1440 + h * 60 + min)
        }
        return cal.timeInMillis
    }
}

class AutoDetectService : Service() {
    companion object {
        private const val TAG = "OpenTransitAutoDetect"
        const val CHANNEL_BG_ID = "opentransit_auto_detect"
        const val CHANNEL_PROMPT_ID = "opentransit_detect_prompt"
        const val NOTIF_BG_ID = 4301
        const val NOTIF_PROMPT_ID = 4302
        const val ACTION_START = "eu.openblue.transit.action.AUTO_DETECT_START"
        const val ACTION_STOP = "eu.openblue.transit.action.AUTO_DETECT_STOP"
        const val ACTION_CONFIRM = "eu.openblue.transit.action.AUTO_DETECT_CONFIRM"
        const val ACTION_DISMISS = "eu.openblue.transit.action.AUTO_DETECT_DISMISS"
        const val EXTRA_OPEN_EXIT_PICKER = "eu.openblue.transit.extra.OPEN_EXIT_PICKER"
        private const val MAX_ACCURACY_M = 75f
        private const val MIN_MOVE_SPEED_MPS = 3.8f // ~13.7 km/h
        private const val MIN_DEPART_DIST_M = 90f
        private const val MATCH_COOLDOWN_MS = 20_000L
        private const val DISMISS_TTL_MS = 30 * 60_000L
    }

    private val api = OpenTransitApi()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var locationManager: LocationManager? = null

    private var anchorLocation: Location? = null
    private var lastMatchQueryMs = 0L
    private var isMatching = false
    private var pendingCandidate: TripMatchCandidate? = null
    private val dismissedTrips = mutableMapOf<Long, Long>()

    private val locationListener = LocationListener { loc ->
        onLocationUpdate(loc)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLang.init(this)
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLang.init(this)
        when (intent?.action) {
            ACTION_STOP -> {
                stopAllAndSelf()
                return START_NOT_STICKY
            }
            ACTION_CONFIRM -> {
                val cand = pendingCandidate ?: AutoDetectController.consumePendingCandidate()
                cancelPromptNotification()
                pendingCandidate = null
                if (cand != null) {
                    AutoDetectController.buildTrackingPayload(cand)?.let { payload ->
                        TripTrackingController.startTracking(this, payload)
                    }
                    AutoDetectController.updateState(
                        AutoDetectUiState(
                            isRunning = true,
                            statusText = trStatic("Sleduji spoj ${cand.line}", "Tracking ${cand.line}"),
                            pendingCandidate = null
                        )
                    )
                }
                return START_STICKY
            }
            ACTION_DISMISS -> {
                val cand = pendingCandidate
                if (cand != null) {
                    dismissedTrips[cand.tripId] = System.currentTimeMillis()
                }
                cancelPromptNotification()
                pendingCandidate = null
                AutoDetectController.updateState(
                    AutoDetectUiState(
                        isRunning = true,
                        statusText = trStatic("Aktivní na pozadí • čekám na jízdu", "Active in background • waiting for ride"),
                        pendingCandidate = null
                    )
                )
                return START_STICKY
            }
        }

        val hasLoc = hasLocationPermission()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (hasLoc) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
        } else 0

        ServiceCompat.startForeground(
            this,
            NOTIF_BG_ID,
            buildBackgroundNotification(trStatic("Čekám na nástup do spoje…", "Waiting for boarding…")),
            fgsType
        )
        if (hasLoc) {
            startLocationUpdates()
            AutoDetectController.updateState(
                AutoDetectUiState(
                    isRunning = true,
                    statusText = trStatic("Aktivní na pozadí • čekám na jízdu", "Active in background • waiting for ride"),
                    pendingCandidate = pendingCandidate
                )
            )
        } else {
            AutoDetectController.updateState(
                AutoDetectUiState(
                    isRunning = true,
                    statusText = trStatic("Chybí oprávnění polohy", "Location permission missing"),
                    pendingCandidate = null
                )
            )
        }
        return START_STICKY
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        stopLocationUpdates()
        val lm = getSystemService(LocationManager::class.java) ?: return
        locationManager = lm
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 8000L, 15f, locationListener, Looper.getMainLooper())
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 15000L, 25f, locationListener, Looper.getMainLooper())
            }
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null && (!last.hasAccuracy() || last.accuracy <= MAX_ACCURACY_M)) {
                anchorLocation = last
            }
        } catch (_: Exception) {
        }
    }

    private fun stopLocationUpdates() {
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
    }

    private fun onLocationUpdate(loc: Location) {
        if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) return

        // If user is already actively tracking a trip, stay quiet & reset anchor
        if (TripTrackingController.activeTrip.value != null) {
            if (pendingCandidate != null) {
                cancelPromptNotification()
                pendingCandidate = null
            }
            anchorLocation = loc
            return
        }

        val speed = if (loc.hasSpeed()) loc.speed else 0f
        if (speed < 2.5f) {
            // Stationary / walking at or near a stop -> update boarding anchor
            anchorLocation = loc
            return
        }

        val anchor = anchorLocation ?: run {
            anchorLocation = loc
            return
        }

        val movedMeters = anchor.distanceTo(loc)
        val nowMs = System.currentTimeMillis()
        if (speed >= MIN_MOVE_SPEED_MPS && movedMeters >= MIN_DEPART_DIST_M && !isMatching && (nowMs - lastMatchQueryMs) >= MATCH_COOLDOWN_MS) {
            lastMatchQueryMs = nowMs
            isMatching = true
            val bearing = if (loc.hasBearing()) loc.bearing.toDouble() else anchor.bearingTo(loc).let { if (it < 0) it + 360.0 else it.toDouble() }
            val shareAllowed = getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)
                .getBoolean("share_live_delays", false)
            serviceScope.launch {
                try {
                    val onlineCandidates = if (shareAllowed) {
                        api.matchTrip(
                            currentLat = loc.latitude,
                            currentLon = loc.longitude,
                            boardingLat = anchor.latitude,
                            boardingLon = anchor.longitude,
                            speedMps = speed.toDouble(),
                            bearingDeg = bearing
                        )
                    } else {
                        emptyList()
                    }
                    val candidates = if (onlineCandidates.isNotEmpty()) {
                        onlineCandidates
                    } else if (OfflineTimetableEngine.isDownloaded(this@AutoDetectService)) {
                        OfflineTimetableEngine.matchTrip(
                            context = this@AutoDetectService,
                            currentLat = loc.latitude,
                            currentLon = loc.longitude,
                            boardingLat = anchor.latitude,
                            boardingLon = anchor.longitude,
                            bearingDeg = bearing
                        )
                    } else {
                        emptyList()
                    }
                    // Prune expired dismissals
                    val cutoff = System.currentTimeMillis() - DISMISS_TTL_MS
                    dismissedTrips.entries.removeAll { it.value < cutoff }

                    val best = candidates.firstOrNull { c ->
                        c.confidence >= 45 && c.stops.size >= 2 && c.tripId !in dismissedTrips
                    }
                    if (best != null && pendingCandidate?.tripId != best.tripId) {
                        pendingCandidate = best
                        showConfirmationNotification(best)
                        AutoDetectController.updateState(
                            AutoDetectUiState(
                                isRunning = true,
                                statusText = trStatic(
                                    "Rozpoznán spoj ${best.line} (${best.confidence} %)",
                                    "Detected ${best.line} (${best.confidence}%)"
                                ),
                                pendingCandidate = best
                            )
                        )
                        Log.i(TAG, "Matched trip ${best.line} -> ${best.headsign} (conf=${best.confidence}%)")
                    }
                } finally {
                    isMatching = false
                }
            }
        }
    }

    private fun launchLiveTrackingForCandidate(cand: TripMatchCandidate) {
        val trackedStops = cand.stops.mapNotNull { s ->
            val ms = parseTimeEpochMs(cand.date, s.time) ?: return@mapNotNull null
            TrackedStop(
                stopIndex = s.index,
                name = s.name,
                timeText = s.time,
                epochMs = ms,
                lat = s.latitude,
                lon = s.longitude,
                platformCode = s.platformCode
            )
        }
        if (trackedStops.size < 2) return

        val boarding = trackedStops.first()
        val alighting = trackedStops.last()
        val key = "${cand.date}:${cand.tripId}:${boarding.stopIndex}:${alighting.stopIndex}:${boarding.timeText}"
        val payload = TrackedTripPayload(
            trackingKey = key,
            tripId = cand.tripId,
            baseDateStr = cand.date,
            lineLabel = formatCandidateLineLabel(cand),
            headsign = cand.headsign,
            agencyName = cand.agencyName,
            boardingStop = boarding,
            alightingStop = alighting,
            rideStops = trackedStops,
            initialDelaySeconds = cand.liveDelaySeconds,
            startAlreadyBoarded = true
        )
        TripTrackingController.startTracking(this, payload)
    }

    private fun formatCandidateLineLabel(cand: TripMatchCandidate): String {
        val prefix = when (cand.routeType) {
            0, in 900..999 -> "Tram "
            1, in 400..405 -> "Metro "
            2, in 100..199 -> trStatic("Vlak ", "Train ")
            11, 800 -> trStatic("Trolejbus ", "Trolleybus ")
            3, in 200..299, in 700..799 -> "Bus "
            else -> ""
        }
        return if (cand.line.isNotBlank()) "$prefix${cand.line}" else "$prefix${trStatic("Spoj", "Trip")}".trim()
    }

    private fun parseTimeEpochMs(dateStr: String, timeStr: String): Long? {
        val regex = Regex("^(\\d{2}):(\\d{2})(?:\\s*\\(\\+(\\d+)d\\))?$")
        val m = regex.matchEntire(timeStr.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        val extraDays = m.groupValues[3].toIntOrNull() ?: 0
        val baseDate = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateStr) }.getOrNull() ?: return null
        val cal = Calendar.getInstance().apply {
            time = baseDate
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, extraDays * 1440 + h * 60 + min)
        }
        return cal.timeInMillis
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val bgChannel = NotificationChannel(
                CHANNEL_BG_ID,
                trStatic("Automatická detekce jízdy (pozadí)", "Auto trip detection (background)"),
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = trStatic(
                    "Tichá služba na pozadí pro rozpoznání nástupu do MHD/vlaku",
                    "Silent background service to detect boarding public transit"
                )
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            val promptChannel = NotificationChannel(
                CHANNEL_PROMPT_ID,
                trStatic("Potvrzení rozpoznaného spoje", "Detected trip confirmation"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = trStatic(
                    "Zeptá se, zda chceš sledovat rozpoznaný spoj",
                    "Asks whether you want to track a detected trip"
                )
                enableVibration(true)
            }
            nm.createNotificationChannel(bgChannel)
            nm.createNotificationChannel(promptChannel)
        }
    }

    private fun buildBackgroundNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, AutoDetectService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_BG_ID)
            .setSmallIcon(R.drawable.ic_notif_transit)
            .setContentTitle(trStatic("OpenTransit • Auto-detekce jízdy", "OpenTransit • Auto trip detection"))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setColor(0xFF0099FF.toInt())
            .setContentIntent(openIntent)
            .addAction(0, trStatic("Vypnout", "Turn off"), stopIntent)
            .build()
    }

    private fun showConfirmationNotification(cand: TripMatchCandidate) {
        val openIntent = PendingIntent.getActivity(
            this,
            12,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Clicking "Ano, sledovat" opens MainActivity directly to the exit stop picker screen;
        // live tracking notification only starts once the user selects their alighting stop.
        val confirmIntent = PendingIntent.getActivity(
            this,
            13,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_EXIT_PICKER, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismissIntent = PendingIntent.getService(
            this,
            14,
            Intent(this, AutoDetectService::class.java).apply { action = ACTION_DISMISS },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val lineTitle = AutoDetectController.formatCandidateLineLabel(cand)
        val body = buildString {
            if (cand.headsign.isNotBlank()) append(trStatic("směr ${cand.headsign}", "towards ${cand.headsign}"))
            if (cand.nextStopName.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(trStatic("další: ${cand.nextStopName} (${cand.nextStopTime})", "next: ${cand.nextStopName} (${cand.nextStopTime})"))
            }
        }

        val notif = NotificationCompat.Builder(this, CHANNEL_PROMPT_ID)
            .setSmallIcon(R.drawable.ic_notif_transit)
            .setContentTitle(trStatic("Jedeš spojem $lineTitle?", "Are you on $lineTitle?"))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setColor(0xFF0099FF.toInt())
            .setContentIntent(openIntent)
            .addAction(0, trStatic("Ano, sledovat", "Yes, track"), confirmIntent)
            .addAction(0, trStatic("Ne", "No"), dismissIntent)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_PROMPT_ID, notif)
    }

    private fun cancelPromptNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.cancel(NOTIF_PROMPT_ID)
    }

    private fun stopAllAndSelf() {
        stopLocationUpdates()
        cancelPromptNotification()
        pendingCandidate = null
        AutoDetectController.updateState(AutoDetectUiState(isRunning = false, statusText = trStatic("Vypnuto", "Off"), pendingCandidate = null))
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val nm = getSystemService(NotificationManager::class.java)
        nm.cancel(NOTIF_BG_ID)
        stopSelf()
    }

    override fun onDestroy() {
        stopLocationUpdates()
        serviceScope.cancel()
        super.onDestroy()
    }
}

