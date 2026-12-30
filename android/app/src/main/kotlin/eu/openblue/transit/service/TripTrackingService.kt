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
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import eu.openblue.transit.MainActivity
import eu.openblue.transit.R
import eu.openblue.transit.data.OpenTransitApi
import eu.openblue.transit.data.PassThroughStopAnchor
import eu.openblue.transit.ui.theme.AppLang
import eu.openblue.transit.ui.theme.trStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class TrackedStop(
    val stopIndex: Long,
    val name: String,
    val timeText: String,
    val epochMs: Long,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val platformCode: String = ""
)

data class TrackedTripPayload(
    val trackingKey: String,
    val tripId: Long,
    val baseDateStr: String,
    val lineLabel: String,
    val headsign: String,
    val agencyName: String,
    val boardingStop: TrackedStop,
    val alightingStop: TrackedStop,
    val rideStops: List<TrackedStop>,
    val initialDelaySeconds: Int? = null,
    val startAlreadyBoarded: Boolean = false,
    val upcomingLegs: List<TrackedTripPayload> = emptyList(),
    val chainIndex: Int = 0,
    val chainTotal: Int = 1,
    val tripPlanName: String? = null
)

data class TrackingLogEntry(
    val timeText: String,
    val eventType: String, // "enter" or "exit"
    val stopName: String,
    val delaySeconds: Int
)

data class LiveTrackingStatus(
    val isBoarded: Boolean = false,
    val gpsActive: Boolean = false,
    val hasGpsFix: Boolean = false,
    val lastReachedStopIdx: Int = -1,
    val activeGeofenceStopIdx: Int = -1,
    val delaySeconds: Int? = null,
    val lastReportedStopName: String? = null,
    val reportsSent: Int = 0,
    val eventLog: List<TrackingLogEntry> = emptyList()
)

object TripTrackingController {
    private val _activeTrip = MutableStateFlow<TrackedTripPayload?>(null)
    val activeTrip: StateFlow<TrackedTripPayload?> = _activeTrip.asStateFlow()

    private val _status = MutableStateFlow(LiveTrackingStatus())
    val status: StateFlow<LiveTrackingStatus> = _status.asStateFlow()

    private val _changeExitPickerOpen = MutableStateFlow(false)
    val changeExitPickerOpen: StateFlow<Boolean> = _changeExitPickerOpen.asStateFlow()

    fun openChangeExitPicker() {
        if (_activeTrip.value != null) {
            _changeExitPickerOpen.value = true
        }
    }

    fun closeChangeExitPicker() {
        _changeExitPickerOpen.value = false
    }

    fun changeAlightingStop(context: Context, newAlighting: TrackedStop, newRideStops: List<TrackedStop>) {
        val current = _activeTrip.value ?: return
        if (newRideStops.size < 2) return
        _activeTrip.value = current.copy(
            alightingStop = newAlighting,
            rideStops = newRideStops
        )
        _changeExitPickerOpen.value = false
        val intent = Intent(context, TripTrackingService::class.java).apply {
            action = TripTrackingService.ACTION_REFRESH_ALIGHTING
        }
        context.startService(intent)
    }

    fun startTracking(context: Context, payload: TrackedTripPayload) {
        _activeTrip.value = payload
        _status.value = LiveTrackingStatus(delaySeconds = payload.initialDelaySeconds)
        val intent = Intent(context, TripTrackingService::class.java).apply {
            action = TripTrackingService.ACTION_START
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun updateStopsIfMatching(trackingKey: String, rideStops: List<TrackedStop>) {
        val current = _activeTrip.value ?: return
        if (current.trackingKey == trackingKey && rideStops.size >= 2) {
            _activeTrip.value = current.copy(rideStops = rideStops)
        }
    }

    fun stopTracking(context: Context) {
        _activeTrip.value = null
        _status.value = LiveTrackingStatus()
        _changeExitPickerOpen.value = false
        val intent = Intent(context, TripTrackingService::class.java).apply {
            action = TripTrackingService.ACTION_STOP
        }
        context.startService(intent)
    }

    internal fun setActiveTripInternal(payload: TrackedTripPayload) {
        _activeTrip.value = payload
        _status.value = LiveTrackingStatus(
            isBoarded = payload.startAlreadyBoarded,
            lastReachedStopIdx = if (payload.startAlreadyBoarded) 0 else -1,
            delaySeconds = payload.initialDelaySeconds
        )
    }

    internal fun updateStatus(status: LiveTrackingStatus) {
        _status.value = status
    }

    internal fun clearState() {
        _activeTrip.value = null
        _status.value = LiveTrackingStatus()
        _changeExitPickerOpen.value = false
    }
}

class TripTrackingService : Service() {
    companion object {
        private const val TAG = "OpenTransitGPS"
        const val OLD_CHANNEL_ID = "opentransit_live_trip"
        const val CHANNEL_ID = "opentransit_live_trip_v2"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "eu.openblue.transit.action.START_TRACKING"
        const val ACTION_STOP = "eu.openblue.transit.action.STOP_TRACKING"
        const val ACTION_BOARDED = "eu.openblue.transit.action.MARK_BOARDED"
        const val ACTION_NEXT_LEG = "eu.openblue.transit.action.NEXT_LEG"
        const val ACTION_START_FROM_AUTODETECT = "eu.openblue.transit.action.START_FROM_AUTODETECT"
        const val ACTION_REFRESH_ALIGHTING = "eu.openblue.transit.action.REFRESH_ALIGHTING"
        const val EXTRA_OPEN_CHANGE_EXIT = "eu.openblue.transit.extra.OPEN_CHANGE_EXIT"
        private const val GEOFENCE_ENTER_M = 65f
        private const val GEOFENCE_EXIT_M = 100f
        private const val MAX_ACCURACY_M = 75f
        private const val PASSTHROUGH_CPA_RADIUS_M = 120f
        private const val PASSTHROUGH_RECEDE_DELTA_M = 20f
    }

    private val api = OpenTransitApi()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null
    private var passThroughFetchJob: Job? = null
    private var passThroughAnchors: List<PassThroughStopAnchor> = emptyList()
    private val passThroughMinDist = HashMap<String, Float>()
    private val passedThroughKeys = HashSet<String>()

    private var locationManager: LocationManager? = null
    private var gpsActive = false
    private var lastLocation: Location? = null
    private var lastLocationTimeMs = 0L

    private var isBoarded = false
    private var wasNearBoardingStop = false
    private var alightingAlertSent = false
    private var lastReachedStopIdx = -1
    private var activeGeofenceStopIdx = -1
    private var currentDelaySeconds: Int? = null
    private var lastReportedStopName: String? = null
    private var reportsSent = 0
    private val eventLog = mutableListOf<TrackingLogEntry>()
    private var shapeFromStopIdx = -1
    private val shapeBreadcrumbs = mutableListOf<Pair<Double, Double>>()

    private val locationListener = LocationListener { loc ->
        onLocationUpdate(loc)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLang.init(this)
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLang.init(this)
        if (intent?.action == ACTION_STOP) {
            stopTrackingAndSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_BOARDED) {
            val payload = TripTrackingController.activeTrip.value
            if (payload != null && !isBoarded) {
                isBoarded = true
                if (lastReachedStopIdx < 0) lastReachedStopIdx = 0
                activeGeofenceStopIdx = -1
                val nowMs = System.currentTimeMillis()
                val lat = lastLocation?.latitude ?: payload.boardingStop.lat
                val lon = lastLocation?.longitude ?: payload.boardingStop.lon
                recordGeofenceEvent(payload, payload.boardingStop, "exit", nowMs, lat, lon, updateDelay = true)
                publishStatus()
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIFICATION_ID, buildNotification(payload, nowMs))
                eu.openblue.transit.widget.LiveTripWidgetProvider.updateAll(this, payload, TripTrackingController.status.value, nowMs, force = true)
            }
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_NEXT_LEG) {
            advanceToNextLeg(System.currentTimeMillis())
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_REFRESH_ALIGHTING) {
            val payload = TripTrackingController.activeTrip.value
            if (payload != null) {
                val maxIdx = (payload.rideStops.lastIndex).coerceAtLeast(1)
                if (lastReachedStopIdx > maxIdx) lastReachedStopIdx = maxIdx
                if (activeGeofenceStopIdx > maxIdx) activeGeofenceStopIdx = -1
                alightingAlertSent = false
                val nowMs = System.currentTimeMillis()
                publishStatus()
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIFICATION_ID, buildNotification(payload, nowMs))
                eu.openblue.transit.widget.LiveTripWidgetProvider.updateAll(this, payload, TripTrackingController.status.value, nowMs, force = true)
            }
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_START_FROM_AUTODETECT) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.cancel(AutoDetectService.NOTIF_PROMPT_ID)
            val cand = AutoDetectController.consumePendingCandidate()
            val autoPayload = cand?.let { AutoDetectController.buildTrackingPayload(it) }
            if (autoPayload != null) {
                TripTrackingController.setActiveTripInternal(autoPayload)
            }
        }

        val payload = TripTrackingController.activeTrip.value
        if (payload == null) {
            stopTrackingAndSelf()
            return START_NOT_STICKY
        }

        isBoarded = payload.startAlreadyBoarded
        wasNearBoardingStop = payload.startAlreadyBoarded
        alightingAlertSent = false
        lastReachedStopIdx = if (payload.startAlreadyBoarded) 0 else -1
        activeGeofenceStopIdx = -1
        currentDelaySeconds = payload.initialDelaySeconds
        lastReportedStopName = null
        reportsSent = 0
        eventLog.clear()
        loadPassThroughAnchors(payload.tripId)

        val hasLocationPerm = hasLocationPermission()
        val hasBgLocationPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        val fromBgNotif = intent?.action == ACTION_START_FROM_AUTODETECT
        val initialNotif = buildNotification(payload, System.currentTimeMillis())

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (hasLocationPerm && (!fromBgNotif || hasBgLocationPerm)) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, initialNotif, fgsType)
        } catch (e: Exception) {
            // Android 14+ fallback if background FGS location type throws ForegroundServiceStartNotAllowedException or SecurityException
            Log.w(TAG, "Primary startForeground failed (${e.javaClass.simpleName}), falling back to SPECIAL_USE", e)
            try {
                val fallbackType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else 0
                ServiceCompat.startForeground(this, NOTIFICATION_ID, initialNotif, fallbackType)
            } catch (e2: Exception) {
                Log.w(TAG, "Fallback startForeground also failed, posting notification directly", e2)
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, initialNotif)
            }
        }
        // Always ensure notification is visible immediately
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, initialNotif)

        if (hasLocationPerm) {
            startLocationUpdates()
        }
        publishStatus()
        eu.openblue.transit.widget.LiveTripWidgetProvider.updateAll(this, payload, TripTrackingController.status.value, System.currentTimeMillis(), force = true)
        startTicker()
        return START_NOT_STICKY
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
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000L, 5f, locationListener, Looper.getMainLooper())
                gpsActive = true
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 15f, locationListener, Looper.getMainLooper())
                gpsActive = true
            }
            val lastKnown = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (lastKnown != null) {
                onLocationUpdate(lastKnown)
            }
        } catch (_: Exception) {
            gpsActive = false
        }
    }

    private fun stopLocationUpdates() {
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
        gpsActive = false
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        if (lat1 == 0.0 || lon1 == 0.0 || lat2 == 0.0 || lon2 == 0.0) return Float.MAX_VALUE
        val results = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, results)
        return results[0]
    }

    private data class SegmentProjection(
        val t: Float,
        val perpDistM: Float,
        val segLenM: Float
    )

    private fun projectStopOntoSegment(
        aLat: Double, aLon: Double,
        bLat: Double, bLon: Double,
        pLat: Double, pLon: Double
    ): SegmentProjection? {
        if (aLat == 0.0 || aLon == 0.0 || bLat == 0.0 || bLon == 0.0 || pLat == 0.0 || pLon == 0.0) return null
        val cosLat = kotlin.math.cos(Math.toRadians((aLat + bLat) * 0.5))
        val mPerDegLat = 111_320.0
        val mPerDegLon = 111_320.0 * cosLat

        val bx = (bLon - aLon) * mPerDegLon
        val by = (bLat - aLat) * mPerDegLat
        val segLenSq = bx * bx + by * by
        if (segLenSq < 1.0) return null
        val segLen = kotlin.math.sqrt(segLenSq)

        val px = (pLon - aLon) * mPerDegLon
        val py = (pLat - aLat) * mPerDegLat
        val rawT = (px * bx + py * by) / segLenSq
        val clampedT = rawT.coerceIn(0.0, 1.0)
        val cx = clampedT * bx
        val cy = clampedT * by
        val perpDist = kotlin.math.hypot(px - cx, py - cy)
        return SegmentProjection(
            t = rawT.toFloat(),
            perpDistM = perpDist.toFloat(),
            segLenM = segLen.toFloat()
        )
    }

    private fun onLocationUpdate(loc: Location) {
        if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) {
            Log.d(TAG, "Ignoring low-accuracy GPS fix: ${loc.accuracy}m")
            return
        }
        val prevLoc = lastLocation
        val prevTimeMs = lastLocationTimeMs
        val nowMs = System.currentTimeMillis()
        lastLocation = loc
        lastLocationTimeMs = nowMs

        val payload = TripTrackingController.activeTrip.value ?: return
        val stops = if (payload.rideStops.size >= 2) payload.rideStops else listOf(payload.boardingStop, payload.alightingStop)

        val distToBoarding = distanceMeters(loc.latitude, loc.longitude, payload.boardingStop.lat, payload.boardingStop.lon)
        if (distToBoarding <= 250f) {
            wasNearBoardingStop = true
        }

        // 1. Boarding detection via GPS
        if (!isBoarded) {
            val secondStop = stops.getOrNull(1)
            val distBoardingToSecond = if (secondStop != null) {
                distanceMeters(payload.boardingStop.lat, payload.boardingStop.lon, secondStop.lat, secondStop.lon)
            } else Float.MAX_VALUE
            val distNowToSecond = if (secondStop != null) {
                distanceMeters(loc.latitude, loc.longitude, secondStop.lat, secondStop.lon)
            } else Float.MAX_VALUE

            val movingFast = loc.hasSpeed() && loc.speed >= 4.0f // >= 14.4 km/h
            val departedTowardSecond = wasNearBoardingStop && distToBoarding > GEOFENCE_EXIT_M && (distNowToSecond + 80f < distBoardingToSecond)
            val reachedStopIdx = (1..stops.lastIndex).firstOrNull { idx ->
                distanceMeters(loc.latitude, loc.longitude, stops[idx].lat, stops[idx].lon) <= GEOFENCE_ENTER_M
            } ?: -1

            val nearScheduleWindow = nowMs >= payload.boardingStop.epochMs - 15L * 60_000L
            if (nearScheduleWindow && ((wasNearBoardingStop && movingFast) || departedTowardSecond || reachedStopIdx > 0)) {
                isBoarded = true
                if (reachedStopIdx > 0) {
                    lastReachedStopIdx = reachedStopIdx - 1
                    activeGeofenceStopIdx = reachedStopIdx
                    recordGeofenceEvent(payload, stops[reachedStopIdx], "enter", nowMs, loc.latitude, loc.longitude, updateDelay = false)
                    if (reachedStopIdx == stops.lastIndex) {
                        maybeTriggerAlightingVibration()
                    }
                } else if (distToBoarding > GEOFENCE_EXIT_M) {
                    lastReachedStopIdx = 0
                    activeGeofenceStopIdx = -1
                    recordGeofenceEvent(payload, payload.boardingStop, "exit", nowMs, loc.latitude, loc.longitude, updateDelay = true, exitCompSec = estimateExitTravelSeconds(distToBoarding, loc))
                } else {
                    activeGeofenceStopIdx = 0
                    recordGeofenceEvent(payload, payload.boardingStop, "enter", nowMs, loc.latitude, loc.longitude, updateDelay = false)
                }
            }
        } else {
            // 2. If currently inside a stop's geofence, check for EXIT first
            if (activeGeofenceStopIdx in stops.indices) {
                val activeStop = stops[activeGeofenceStopIdx]
                val distActive = distanceMeters(loc.latitude, loc.longitude, activeStop.lat, activeStop.lon)

                if (distActive > GEOFENCE_EXIT_M) {
                    lastReachedStopIdx = activeGeofenceStopIdx
                    activeGeofenceStopIdx = -1
                    recordGeofenceEvent(payload, activeStop, "exit", nowMs, loc.latitude, loc.longitude, updateDelay = true, exitCompSec = estimateExitTravelSeconds(distActive, loc))
                    if (lastReachedStopIdx == stops.lastIndex - 1) {
                        maybeTriggerAlightingVibration()
                    }
                }
            }

            // 3. When en route (not inside a geofence), check next stop + GPS dropout recovery
            if (activeGeofenceStopIdx !in stops.indices) {
                // Optional opt-in crowdsourced route shape recording (strictly between tracked stops, NEVER outside)
                if (lastReachedStopIdx in 0 until stops.lastIndex) {
                    if (getPrefs().getBoolean("contribute_route_shapes", false) && loc.accuracy <= 38f) {
                        if (shapeFromStopIdx != lastReachedStopIdx) {
                            shapeBreadcrumbs.clear()
                            shapeFromStopIdx = lastReachedStopIdx
                            val s0 = stops[lastReachedStopIdx]
                            if (s0.lat != 0.0 || s0.lon != 0.0) {
                                shapeBreadcrumbs.add(s0.lat to s0.lon)
                            }
                        }
                        if (shapeBreadcrumbs.size < 260) {
                            val lastPt = shapeBreadcrumbs.lastOrNull()
                            if (lastPt == null || distanceMeters(lastPt.first, lastPt.second, loc.latitude, loc.longitude) >= 15f) {
                                shapeBreadcrumbs.add(loc.latitude to loc.longitude)
                            }
                        }
                    } else if (shapeBreadcrumbs.isNotEmpty()) {
                        shapeBreadcrumbs.clear()
                        shapeFromStopIdx = -1
                    }
                }

                val expectedNextIdx = lastReachedStopIdx + 1
                if (expectedNextIdx in stops.indices) {
                    val expectedStop = stops[expectedNextIdx]
                    val distExpected = distanceMeters(loc.latitude, loc.longitude, expectedStop.lat, expectedStop.lon)

                    if (distExpected <= GEOFENCE_ENTER_M) {
                        // Submit completed stop-to-stop segment shape if opt-in enabled
                        if (getPrefs().getBoolean("contribute_route_shapes", false)
                            && shapeFromStopIdx == expectedNextIdx - 1
                            && shapeBreadcrumbs.size >= 3
                        ) {
                            val prevStop = stops[expectedNextIdx - 1]
                            val snapshot = shapeBreadcrumbs.toList() + (loc.latitude to loc.longitude)
                            shapeBreadcrumbs.clear()
                            shapeFromStopIdx = -1
                            submitRouteShapeSegmentAsync(payload, prevStop, expectedStop, snapshot)
                        } else {
                            shapeBreadcrumbs.clear()
                            shapeFromStopIdx = -1
                        }
                        // Normal sequential ENTER at the expected next stop
                        activeGeofenceStopIdx = expectedNextIdx
                        recordGeofenceEvent(payload, expectedStop, "enter", nowMs, loc.latitude, loc.longitude, updateDelay = false)
                        if (expectedNextIdx == stops.lastIndex) {
                            maybeTriggerAlightingVibration()
                        }
                    } else {
                        // Recovery A: Did GPS come back right at ANY later stop (including the final stop)?
                        val matchedAheadIdx = ((expectedNextIdx + 1)..stops.lastIndex).firstOrNull { idx ->
                            distanceMeters(loc.latitude, loc.longitude, stops[idx].lat, stops[idx].lon) <= GEOFENCE_ENTER_M
                        }

                        if (matchedAheadIdx != null) {
                            // Interpolate passing times for all skipped stops between prevLoc (or lastReachedStop) and matchedAheadIdx
                            val anchorLat = prevLoc?.latitude ?: stops.getOrNull(lastReachedStopIdx)?.lat ?: payload.boardingStop.lat
                            val anchorLon = prevLoc?.longitude ?: stops.getOrNull(lastReachedStopIdx)?.lon ?: payload.boardingStop.lon
                            val anchorTimeMs = if (prevLoc != null && prevTimeMs in 1 until nowMs) {
                                prevTimeMs
                            } else {
                                (stops.getOrNull(lastReachedStopIdx)?.epochMs ?: payload.boardingStop.epochMs) + (currentDelaySeconds ?: 0) * 1000L
                            }
                            val spanMs = (nowMs - anchorTimeMs).coerceAtLeast(1000L)

                            for (sIdx in expectedNextIdx until matchedAheadIdx) {
                                val skipped = stops[sIdx]
                                val proj = projectStopOntoSegment(anchorLat, anchorLon, loc.latitude, loc.longitude, skipped.lat, skipped.lon)
                                val frac = if (proj != null && proj.t in 0.02f..0.98f) {
                                    proj.t
                                } else {
                                    (sIdx - expectedNextIdx + 1).toFloat() / (matchedAheadIdx - expectedNextIdx + 1).toFloat()
                                }
                                val estPassMs = anchorTimeMs + (spanMs * frac).toLong()
                                lastReachedStopIdx = sIdx
                                recordGeofenceEvent(
                                    payload = payload,
                                    stop = skipped,
                                    eventType = "exit",
                                    nowMs = estPassMs,
                                    lat = skipped.lat,
                                    lon = skipped.lon,
                                    updateDelay = true,
                                    reportToApi = false
                                )
                            }

                            activeGeofenceStopIdx = matchedAheadIdx
                            recordGeofenceEvent(payload, stops[matchedAheadIdx], "enter", nowMs, loc.latitude, loc.longitude, updateDelay = false)
                            if (matchedAheadIdx == stops.lastIndex) {
                                maybeTriggerAlightingVibration()
                            }
                        } else if (prevLoc != null && prevTimeMs in 1 until nowMs) {
                            // Recovery B: Connect prevLoc (before dropout) -> loc (after dropout) and check
                            // if one or more upcoming stops lie on the segment between them!
                            val segDist = distanceMeters(prevLoc.latitude, prevLoc.longitude, loc.latitude, loc.longitude)
                            if (segDist >= 120f) {
                                val spanMs = (nowMs - prevTimeMs).coerceAtLeast(1000L)
                                var sIdx = expectedNextIdx
                                while (sIdx <= stops.lastIndex) {
                                    val candidate = stops[sIdx]
                                    val distNowToCandidate = distanceMeters(loc.latitude, loc.longitude, candidate.lat, candidate.lon)
                                    if (distNowToCandidate <= GEOFENCE_EXIT_M) break

                                    val proj = projectStopOntoSegment(
                                        prevLoc.latitude, prevLoc.longitude,
                                        loc.latitude, loc.longitude,
                                        candidate.lat, candidate.lon
                                    ) ?: break

                                    val corridorMaxM = (proj.segLenM * 0.25f).coerceIn(450f, 1500f)
                                    val betweenEndpoints = proj.t in 0.05f..0.96f && proj.perpDistM <= corridorMaxM

                                    // Extra guard: if there's a next stop after candidate, verify we actually progressed closer to it
                                    val progressedTowardNext = if (sIdx < stops.lastIndex) {
                                        val afterStop = stops[sIdx + 1]
                                        val prevToAfter = distanceMeters(prevLoc.latitude, prevLoc.longitude, afterStop.lat, afterStop.lon)
                                        val nowToAfter = distanceMeters(loc.latitude, loc.longitude, afterStop.lat, afterStop.lon)
                                        nowToAfter + 40f < prevToAfter
                                    } else {
                                        true
                                    }

                                    if (betweenEndpoints && progressedTowardNext) {
                                        val estPassMs = prevTimeMs + (spanMs * proj.t).toLong()
                                        lastReachedStopIdx = sIdx
                                        recordGeofenceEvent(
                                            payload = payload,
                                            stop = candidate,
                                            eventType = "exit",
                                            nowMs = estPassMs,
                                            lat = candidate.lat,
                                            lon = candidate.lon,
                                            updateDelay = true,
                                            reportToApi = false
                                        )
                                        if (lastReachedStopIdx == stops.lastIndex - 1) {
                                            maybeTriggerAlightingVibration()
                                        }
                                        sIdx++
                                    } else {
                                        break
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Pass-through stop delay recalculation (skipped stops between scheduled stops).
            // Updates currentDelaySeconds silently without changing the next scheduled stop shown to the user.
            if (activeGeofenceStopIdx !in stops.indices && lastReachedStopIdx in 0 until stops.lastIndex) {
                checkPassThroughStops(payload, stops, prevLoc, prevTimeMs, loc, nowMs)
            }
        }

        publishStatus()
    }

    private fun loadPassThroughAnchors(tripId: Long) {
        passThroughFetchJob?.cancel()
        passThroughAnchors = emptyList()
        passThroughMinDist.clear()
        passedThroughKeys.clear()
        if (tripId <= 0L) return
        passThroughFetchJob = serviceScope.launch {
            val anchors = api.getTripPassThroughStops(tripId)
            if (TripTrackingController.activeTrip.value?.tripId == tripId) {
                passThroughAnchors = anchors
                Log.i(TAG, "Loaded ${anchors.size} pass-through stop anchors for trip $tripId")
            }
        }
    }

    private fun checkPassThroughStops(
        payload: TrackedTripPayload,
        stops: List<TrackedStop>,
        prevLoc: Location?,
        prevTimeMs: Long,
        loc: Location,
        nowMs: Long
    ) {
        if (passThroughAnchors.isEmpty()) return
        val segStart = stops.getOrNull(lastReachedStopIdx) ?: return
        val segEnd = stops.getOrNull(lastReachedStopIdx + 1) ?: return
        val segDurationMs = segEnd.epochMs - segStart.epochMs
        if (segDurationMs < 60_000L) return

        var updated = false
        for (anchor in passThroughAnchors) {
            if (anchor.afterStopIndex != segStart.stopIndex) continue
            val key = "${anchor.afterStopIndex}:${anchor.name}"
            if (key in passedThroughKeys) continue

            val dist = distanceMeters(loc.latitude, loc.longitude, anchor.latitude, anchor.longitude)
            var passed = false
            var passTimeMs = nowMs

            if (dist <= PASSTHROUGH_CPA_RADIUS_M) {
                val prevMin = passThroughMinDist[key]
                if (prevMin == null || dist < prevMin) {
                    passThroughMinDist[key] = dist
                } else if (dist >= prevMin + PASSTHROUGH_RECEDE_DELTA_M) {
                    passed = true
                    passTimeMs = if (prevTimeMs in 1 until nowMs) (prevTimeMs + nowMs) / 2L else nowMs
                }
            } else if (key in passThroughMinDist) {
                passed = true
                passTimeMs = if (prevTimeMs in 1 until nowMs) (prevTimeMs + nowMs) / 2L else nowMs
            }

            // Fast-speed segment crossing between 3s GPS samples (e.g. express train / highway bus)
            if (!passed && prevLoc != null && prevTimeMs in 1 until nowMs) {
                val proj = projectStopOntoSegment(
                    prevLoc.latitude, prevLoc.longitude,
                    loc.latitude, loc.longitude,
                    anchor.latitude, anchor.longitude
                )
                if (proj != null && proj.segLenM >= 60f && proj.t in 0.05f..0.95f && proj.perpDistM <= 140f) {
                    passed = true
                    passTimeMs = prevTimeMs + ((nowMs - prevTimeMs) * proj.t).toLong()
                }
            }

            if (passed) {
                passedThroughKeys.add(key)
                passThroughMinDist.remove(key)

                val virtualEpochMs = segStart.epochMs + (segDurationMs * anchor.fractionT).toLong()
                val rawDelaySec = ((passTimeMs - virtualEpochMs) / 1000L).toInt().coerceIn(-600, 7200)
                val smoothedDelaySec = currentDelaySeconds?.let { prev ->
                    (prev * 0.55 + rawDelaySec * 0.45).roundToInt()
                } ?: rawDelaySec

                currentDelaySeconds = smoothedDelaySec
                val timeText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(passTimeMs))
                eventLog.add(0, TrackingLogEntry(timeText, "pass", anchor.name, smoothedDelaySec))
                if (eventLog.size > 30) {
                    eventLog.removeAt(eventLog.lastIndex)
                }
                Log.i(TAG, "[pass] ${payload.lineLabel} @ ${anchor.name} (raw=${rawDelaySec}s, smoothed=${smoothedDelaySec}s, next=${segEnd.name})")
                reportDelayAsync(payload, segStart, "pass", smoothedDelaySec, loc.latitude, loc.longitude)
                updated = true
            }
        }

        if (updated) {
            publishStatus()
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, buildNotification(payload, nowMs))
            eu.openblue.transit.widget.LiveTripWidgetProvider.updateAll(this, payload, TripTrackingController.status.value, nowMs, force = true)
        }
    }

    private fun getPrefs() = getSharedPreferences("opentransit_prefs", Context.MODE_PRIVATE)

    private fun estimateExitTravelSeconds(distFromStopM: Float, loc: Location): Int {
        if (!getPrefs().getBoolean("compensate_exit_time", true)) return 0
        val dist = distFromStopM.coerceIn(GEOFENCE_ENTER_M, 180f)
        val speedMps = if (loc.hasSpeed() && loc.speed >= 3.0f) loc.speed else 8.5f
        // Account for acceleration from stop (0.75x exit speed) vs passing straight through (0.95x)
        val avgFactor = if (speedMps >= 14.0f) 0.95f else 0.75f
        return (dist / (speedMps * avgFactor)).roundToInt().coerceIn(4, 25)
    }

    private fun recordGeofenceEvent(
        payload: TrackedTripPayload,
        stop: TrackedStop,
        eventType: String,
        nowMs: Long,
        lat: Double,
        lon: Double,
        updateDelay: Boolean,
        exitCompSec: Int = 0,
        reportToApi: Boolean = true
    ) {
        val effectiveNowMs = if (eventType == "exit" && exitCompSec > 0) nowMs - (exitCompSec * 1000L) else nowMs
        val delaySec = ((effectiveNowMs - stop.epochMs) / 1000L).toInt().coerceIn(-600, 7200)
        if (updateDelay) {
            currentDelaySeconds = delaySec
        }
        val timeText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(effectiveNowMs))
        val logType = if (reportToApi) eventType else "${eventType} (GPS est)"
        eventLog.add(0, TrackingLogEntry(timeText, logType, stop.name, delaySec))
        if (eventLog.size > 30) {
            eventLog.removeAt(eventLog.lastIndex)
        }
        Log.i(TAG, "[$logType] ${payload.lineLabel} @ ${stop.name} (delay=${delaySec}s, comp=-${exitCompSec}s)")
        if (reportToApi) {
            reportDelayAsync(payload, stop, eventType, delaySec, lat, lon)
        }
    }

    private fun inferRouteType(payload: TrackedTripPayload): Int {
        val lbl = payload.lineLabel.trim().uppercase(Locale.ROOT)
        val ag = payload.agencyName.lowercase(Locale.ROOT)
        if (ag.contains("dráhy") || ag.contains("drahy") || ag.contains("regiojet") && !lbl.startsWith("BUS")
            || ag.contains("leo express") || ag.contains("arriva vlaky") || ag.contains("gw train")
            || ag.contains("trilex") || ag.contains("die länderbahn") || ag.contains("zssk")
            || ag.contains("sbb") || ag.contains("ns ") || ag.contains("dsb")
        ) return 2
        if (lbl.startsWith("OS ") || lbl.startsWith("SP ") || lbl.startsWith("R ") || lbl.startsWith("EX ")
            || lbl.startsWith("IC ") || lbl.startsWith("EC ") || lbl.startsWith("SC ") || lbl.startsWith("RJ ")
            || lbl.startsWith("LE ") || lbl.startsWith("EN ") || lbl.startsWith("NJ ") || lbl.startsWith("TL ")
            || lbl.startsWith("METRO") || Regex("^S\\d+$").matches(lbl)
        ) return 2
        return 3
    }

    private fun submitRouteShapeSegmentAsync(
        payload: TrackedTripPayload,
        fromStop: TrackedStop,
        toStop: TrackedStop,
        points: List<Pair<Double, Double>>
    ) {
        if (fromStop.lat == 0.0 && fromStop.lon == 0.0) return
        if (toStop.lat == 0.0 && toStop.lon == 0.0) return
        val rt = inferRouteType(payload)
        serviceScope.launch {
            val accepted = api.postRouteShapeSegment(
                routeType = rt,
                fromLat = fromStop.lat,
                fromLon = fromStop.lon,
                toLat = toStop.lat,
                toLon = toStop.lon,
                points = points
            )
            if (accepted) {
                val p = getPrefs()
                val nextCount = p.getInt("mapped_segments_count", 0) + 1
                p.edit().putInt("mapped_segments_count", nextCount).apply()
                Log.i(TAG, "[shape] Mapped segment ${fromStop.name} -> ${toStop.name} (${points.size} raw pts, total=$nextCount)")
            }
        }
    }

    private fun reportDelayAsync(
        payload: TrackedTripPayload,
        stop: TrackedStop,
        eventType: String,
        delaySec: Int,
        lat: Double,
        lon: Double
    ) {
        if (payload.tripId < 0) return
        if (!getPrefs().getBoolean("share_live_delays", false)) return
        serviceScope.launch {
            val ok = api.postLiveDelay(
                tripId = payload.tripId,
                date = payload.baseDateStr,
                lineLabel = payload.lineLabel,
                stopIndex = stop.stopIndex,
                stopName = stop.name,
                delaySeconds = delaySec,
                latitude = lat,
                longitude = lon,
                eventType = eventType
            )
            if (ok) {
                lastReportedStopName = stop.name
                reportsSent += 1
                publishStatus()
            }
        }
    }

    private fun publishStatus() {
        TripTrackingController.updateStatus(
            LiveTrackingStatus(
                isBoarded = isBoarded,
                gpsActive = gpsActive,
                hasGpsFix = lastLocation != null && (System.currentTimeMillis() - lastLocationTimeMs) < 60_000L,
                lastReachedStopIdx = lastReachedStopIdx,
                activeGeofenceStopIdx = activeGeofenceStopIdx,
                delaySeconds = currentDelaySeconds,
                lastReportedStopName = lastReportedStopName,
                reportsSent = reportsSent,
                eventLog = eventLog.toList()
            )
        )
    }

    private fun advanceToNextLeg(nowMs: Long): TrackedTripPayload? {
        val current = TripTrackingController.activeTrip.value ?: return null
        if (current.upcomingLegs.isEmpty()) return null
        val next = current.upcomingLegs.first()
        isBoarded = next.startAlreadyBoarded
        wasNearBoardingStop = next.startAlreadyBoarded
        alightingAlertSent = false
        lastReachedStopIdx = if (next.startAlreadyBoarded) 0 else -1
        activeGeofenceStopIdx = -1
        currentDelaySeconds = next.initialDelaySeconds
        loadPassThroughAnchors(next.tripId)
        TripTrackingController.setActiveTripInternal(next)
        publishStatus()
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(next, nowMs))
        eu.openblue.transit.widget.LiveTripWidgetProvider.updateAll(this, next, TripTrackingController.status.value, nowMs, force = true)
        Log.i(TAG, "Advanced multi-leg tracking to leg ${next.chainIndex + 1}/${next.chainTotal}: ${next.lineLabel}")
        return next
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            while (isActive) {
                val current = TripTrackingController.activeTrip.value
                if (current == null) {
                    stopTrackingAndSelf()
                    break
                }
                val now = System.currentTimeMillis()
                val delayMs = (currentDelaySeconds ?: 0) * 1000L
                val stops = if (current.rideStops.size >= 2) current.rideStops else listOf(current.boardingStop, current.alightingStop)
                val reachedFinalByGps = lastReachedStopIdx >= stops.lastIndex
                val atFinalGeofence = activeGeofenceStopIdx == stops.lastIndex

                // Multi-leg trip chain: automatically transition to the next leg once this leg finishes!
                if (current.upcomingLegs.isNotEmpty()) {
                    val shouldAdvance = reachedFinalByGps ||
                        (atFinalGeofence && now >= current.alightingStop.epochMs + delayMs + 20_000L) ||
                        (!gpsActive && now >= current.alightingStop.epochMs + delayMs + 30_000L) ||
                        (now >= current.alightingStop.epochMs + delayMs + 2L * 60_000L)
                    if (shouldAdvance) {
                        advanceToNextLeg(now)
                        delay(1000L)
                        continue
                    }
                } else {
                    val longAfterScheduledEnd = !gpsActive && now > current.alightingStop.epochMs + delayMs + 15L * 60_000L
                    val veryLongAfterEnd = now > current.alightingStop.epochMs + delayMs + 45L * 60_000L
                    if ((reachedFinalByGps && now > current.alightingStop.epochMs + delayMs + 10L * 60_000L) || longAfterScheduledEnd || veryLongAfterEnd) {
                        stopTrackingAndSelf()
                        break
                    }
                }
                nm.notify(NOTIFICATION_ID, buildNotification(current, now))
                eu.openblue.transit.widget.LiveTripWidgetProvider.updateAll(this@TripTrackingService, current, TripTrackingController.status.value, now)
                delay(1000L)
            }
        }
    }

    private fun stopTrackingAndSelf() {
        tickerJob?.cancel()
        passThroughFetchJob?.cancel()
        stopLocationUpdates()
        TripTrackingController.clearState()
        eu.openblue.transit.widget.LiveTripWidgetProvider.clearAll(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val nm = getSystemService(NotificationManager::class.java)
        nm.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        passThroughFetchJob?.cancel()
        stopLocationUpdates()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.deleteNotificationChannel(OLD_CHANNEL_ID)
            val channel = NotificationChannel(
                CHANNEL_ID,
                trStatic("Živé sledování spoje", "Live trip tracking"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = trStatic(
                    "Aktivní karta s odpočtem příjezdu spoje a další zastávky (bez zvuku)",
                    "Active card with arrival countdown and next stop (silent)"
                )
                setShowBadge(false)
                enableVibration(false)
                enableLights(false)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(payload: TrackedTripPayload, nowMs: Long): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TripTrackingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val boardedIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, TripTrackingService::class.java).apply { action = ACTION_BOARDED },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextLegIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, TripTrackingService::class.java).apply { action = ACTION_NEXT_LEG },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val changeExitIntent = PendingIntent.getActivity(
            this,
            4,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_CHANGE_EXIT, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val delayMs = (currentDelaySeconds ?: 0) * 1000L
        val boardingMs = payload.boardingStop.epochMs + delayMs
        val alightingMs = payload.alightingStop.epochMs + delayMs
        val stops = if (payload.rideStops.size >= 2) payload.rideStops else listOf(payload.boardingStop, payload.alightingStop)

        val hasFreshGps = lastLocation != null && (nowMs - lastLocationTimeMs) < 60_000L
        val standingAtBoardingStop = hasFreshGps &&
            lastLocation != null &&
            distanceMeters(lastLocation!!.latitude, lastLocation!!.longitude, payload.boardingStop.lat, payload.boardingStop.lon) <= 100f &&
            (!lastLocation!!.hasSpeed() || lastLocation!!.speed < 2.0f)

        val effectivelyBoarded = isBoarded || (!gpsActive && nowMs >= boardingMs) || (gpsActive && !standingAtBoardingStop && nowMs >= boardingMs && !hasFreshGps)

        val colorAccent = ContextCompat.getColor(this, R.color.notif_accent)
        val colorGreen = ContextCompat.getColor(this, R.color.notif_green)
        val colorAmber = ContextCompat.getColor(this, R.color.notif_amber)

        val delayBadge = formatDelayShort(currentDelaySeconds)

        val phaseLabel: String
        val countdownText: String
        val countdownCaption: String
        val collapsedStopText: String
        val bigStopPrimary: String
        val bigStopSecondary: String
        val badgeDrawable: Int
        val badgeColor: Int
        val countdownColor: Int
        var showProgress = false
        var progressMax = 100
        var progressCur = 0
        val headsignLine = buildString {
            if (payload.chainTotal > 1) {
                append(trStatic("Úsek ${payload.chainIndex + 1}/${payload.chainTotal}", "Leg ${payload.chainIndex + 1}/${payload.chainTotal}"))
                if (!payload.tripPlanName.isNullOrBlank()) {
                    append(" (${payload.tripPlanName})")
                }
            }
            if (payload.headsign.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(trStatic("směr ${payload.headsign}", "towards ${payload.headsign}"))
            }
            if (payload.agencyName.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(payload.agencyName)
            }
            if (gpsActive) {
                if (isNotEmpty()) append(" • ")
                append(if (isBoarded) trStatic("GPS: nastoupeno", "GPS: on board") else trStatic("GPS: čekám na nástup", "GPS: waiting to board"))
            }
        }

        val reachedFinalStop = (lastReachedStopIdx >= stops.lastIndex) ||
            (activeGeofenceStopIdx == stops.lastIndex) ||
            (!gpsActive && nowMs >= alightingMs)

        when {
            !effectivelyBoarded -> {
                val platStr = if (payload.boardingStop.platformCode.isNotBlank()) {
                    trStatic(" • nást. ${payload.boardingStop.platformCode}", " • plat. ${payload.boardingStop.platformCode}")
                } else ""
                if (nowMs <= boardingMs) {
                    val remSec = ((boardingMs - nowMs) / 1000L).coerceAtLeast(0L)
                    val waitTag = if (payload.chainIndex > 0) trStatic("PŘESTUP", "TRANSFER") else trStatic("PŘÍJEZD", "ARRIVAL")
                    phaseLabel = if (delayBadge != null) "$waitTag • $delayBadge" else waitTag
                    countdownText = formatCountdown(remSec)
                    countdownCaption = if (payload.chainIndex > 0) trStatic("do odjezdu", "until departure") else trStatic("do příjezdu", "until arrival")
                    countdownColor = if (remSec <= 60L) colorAmber else colorAccent
                } else {
                    val lateSec = ((nowMs - boardingMs) / 1000L).coerceAtLeast(0L)
                    phaseLabel = trStatic("ZPOŽDĚNÍ • ČEKÁM", "DELAY • WAITING")
                    countdownText = "+${formatCountdown(lateSec)}"
                    countdownCaption = trStatic("po odjezdu", "past departure")
                    countdownColor = colorAmber
                }
                collapsedStopText = "${payload.boardingStop.name}$platStr (${payload.boardingStop.timeText})"
                bigStopPrimary = trStatic(
                    "Nástup: ${payload.boardingStop.name}$platStr (${payload.boardingStop.timeText})",
                    "Boarding: ${payload.boardingStop.name}$platStr (${payload.boardingStop.timeText})"
                )
                bigStopSecondary = trStatic(
                    "Výstup: ${payload.alightingStop.name} (${payload.alightingStop.timeText})",
                    "Alighting: ${payload.alightingStop.name} (${payload.alightingStop.timeText})"
                )
                badgeDrawable = R.drawable.notif_badge_blue
                badgeColor = colorAccent
            }

            reachedFinalStop -> {
                phaseLabel = if (delayBadge != null) trStatic("V CÍLI • $delayBadge", "ARRIVED • $delayBadge") else trStatic("V CÍLI", "ARRIVED")
                countdownText = "00:00"
                countdownCaption = trStatic("dojezd", "arrived")
                collapsedStopText = "${payload.alightingStop.name} (${payload.alightingStop.timeText})"
                bigStopPrimary = trStatic(
                    "Dojezd: ${payload.alightingStop.name} (${payload.alightingStop.timeText})",
                    "Arrival: ${payload.alightingStop.name} (${payload.alightingStop.timeText})"
                )
                bigStopSecondary = if (reportsSent > 0) {
                    trStatic("Události odeslány do API ($reportsSent×)", "Events sent to API ($reportsSent×)")
                } else {
                    trStatic("Spoj dorazil do tvé výstupní zastávky", "Trip has arrived at your alighting stop")
                }
                badgeDrawable = R.drawable.notif_badge_green
                badgeColor = colorGreen
                countdownColor = colorGreen
                showProgress = true
                progressMax = 100
                progressCur = 100
            }

            activeGeofenceStopIdx in 0 until stops.lastIndex -> {
                // Currently inside an intermediate stop's geofence (waiting for exit)
                val curStop = stops[activeGeofenceStopIdx]
                val stopTargetMs = curStop.epochMs + delayMs
                val isOverdue = nowMs > stopTargetMs
                val diffSec = kotlin.math.abs(stopTargetMs - nowMs) / 1000L
                val stopsRemaining = stops.lastIndex - activeGeofenceStopIdx

                val totalRideSec = ((alightingMs - boardingMs) / 1000L).coerceAtLeast(1L)
                val elapsedSec = ((nowMs - boardingMs) / 1000L).coerceIn(0L, totalRideSec)
                showProgress = true
                progressMax = totalRideSec.toInt()
                progressCur = elapsedSec.toInt()

                phaseLabel = if (delayBadge != null) trStatic("NA ZASTÁVCE • $delayBadge", "AT STOP • $delayBadge") else trStatic("NA ZASTÁVCE", "AT STOP")
                countdownText = if (isOverdue) "+${formatCountdown(diffSec)}" else formatCountdown(diffSec)
                countdownCaption = if (isOverdue) trStatic("po odjezdu", "past departure") else trStatic("do odjezdu", "until departure")
                collapsedStopText = "${curStop.name} (${curStop.timeText})"
                bigStopPrimary = trStatic("U zastávky: ${curStop.name} (${curStop.timeText})", "At stop: ${curStop.name} (${curStop.timeText})")
                bigStopSecondary = trStatic(
                    "Výstup: ${payload.alightingStop.name} • zbývá $stopsRemaining zast.",
                    "Alighting: ${payload.alightingStop.name} • $stopsRemaining stops left"
                )
                badgeDrawable = R.drawable.notif_badge_green
                badgeColor = colorGreen
                countdownColor = if (isOverdue) colorAmber else colorGreen
            }

            else -> {
                // En route: strictly stay on (lastReachedStopIdx + 1) when GPS is active; do NOT jump on 00:00!
                val nextIdx = if (gpsActive) {
                    (lastReachedStopIdx + 1).coerceIn(1, stops.lastIndex)
                } else {
                    stops.indexOfFirst { (it.epochMs + delayMs) > nowMs }.let { if (it <= 0) stops.lastIndex else it }
                }

                val nextStop = stops[nextIdx]
                val targetNextMs = nextStop.epochMs + delayMs
                val isOverdue = nowMs > targetNextMs
                val diffNextSec = kotlin.math.abs(targetNextMs - nowMs) / 1000L
                val secToEnd = ((alightingMs - nowMs) / 1000L).coerceAtLeast(0L)
                val stopsRemaining = (stops.lastIndex - nextIdx) + 1
                val isLastStop = nextIdx == stops.lastIndex
                if (isLastStop && !isOverdue && diffNextSec <= 90L && isBoarded) {
                    maybeTriggerAlightingVibration()
                }

                val totalRideSec = ((alightingMs - boardingMs) / 1000L).coerceAtLeast(1L)
                val elapsedSec = ((nowMs - boardingMs) / 1000L).coerceIn(0L, totalRideSec)
                showProgress = true
                progressMax = totalRideSec.toInt()
                progressCur = elapsedSec.toInt()

                val basePhase = when {
                    isOverdue && isLastStop -> trStatic("ZPOŽDĚNÍ • VÝSTUP", "DELAY • ALIGHT")
                    isOverdue -> trStatic("ZPOŽDĚNÍ • DALŠÍ", "DELAY • NEXT")
                    isLastStop -> trStatic("VÝSTUP", "ALIGHT")
                    else -> trStatic("DALŠÍ ZASTÁVKA", "NEXT STOP")
                }
                phaseLabel = if (delayBadge != null && !isOverdue) "$basePhase • $delayBadge" else basePhase
                countdownText = if (isOverdue) "+${formatCountdown(diffNextSec)}" else formatCountdown(diffNextSec)
                countdownCaption = when {
                    isOverdue -> trStatic("po plánu", "overdue")
                    isLastStop -> trStatic("vystupujete", "get off")
                    else -> trStatic("do zastávky", "to stop")
                }
                collapsedStopText = "${nextStop.name} (${nextStop.timeText})"
                bigStopPrimary = if (isLastStop) {
                    trStatic("Vystupujete: ${nextStop.name} (${nextStop.timeText})", "Get off: ${nextStop.name} (${nextStop.timeText})")
                } else {
                    trStatic("Další: ${nextStop.name} (${nextStop.timeText})", "Next: ${nextStop.name} (${nextStop.timeText})")
                }
                bigStopSecondary = if (isLastStop) {
                    val nextLeg = payload.upcomingLegs.firstOrNull()
                    if (nextLeg != null) {
                        trStatic(
                            "Přestup → ${nextLeg.lineLabel} (${nextLeg.boardingStop.timeText})",
                            "Transfer → ${nextLeg.lineLabel} (${nextLeg.boardingStop.timeText})"
                        )
                    } else if (reportsSent > 0) {
                        trStatic("Události sdíleny ($reportsSent×)", "Events shared ($reportsSent×)")
                    } else {
                        trStatic("Cílová zastávka tvé trasy", "Destination stop of your route")
                    }
                } else {
                    val remStopsText = if (stops.size > 2) trStatic(" • zbývá $stopsRemaining zast.", " • $stopsRemaining stops left") else ""
                    val endPart = if (nowMs <= alightingMs) {
                        trStatic("za ${formatCountdown(secToEnd)}", "in ${formatCountdown(secToEnd)}")
                    } else {
                        "+${formatCountdown((nowMs - alightingMs) / 1000L)}"
                    }
                    trStatic(
                        "Výstup: ${payload.alightingStop.name} $endPart$remStopsText",
                        "Alighting: ${payload.alightingStop.name} $endPart$remStopsText"
                    )
                }
                badgeDrawable = R.drawable.notif_badge_green
                badgeColor = colorGreen
                countdownColor = if (isOverdue || (isLastStop && diffNextSec <= 90L)) colorAmber else colorGreen
            }
        }

        val collapsedViews = RemoteViews(packageName, R.layout.notification_trip_collapsed).apply {
            setTextViewText(R.id.notif_line_badge, payload.lineLabel)
            setInt(R.id.notif_line_badge, "setBackgroundResource", badgeDrawable)
            setTextColor(R.id.notif_line_badge, badgeColor)
            setTextViewText(R.id.notif_phase_label, phaseLabel)
            setTextViewText(R.id.notif_stop_primary, collapsedStopText)
            setTextViewText(R.id.notif_countdown, countdownText)
            setTextColor(R.id.notif_countdown, countdownColor)
            setTextViewText(R.id.notif_countdown_caption, countdownCaption)
        }

        val expandedViews = RemoteViews(packageName, R.layout.notification_trip_expanded).apply {
            setTextViewText(R.id.notif_big_line_badge, payload.lineLabel)
            setInt(R.id.notif_big_line_badge, "setBackgroundResource", badgeDrawable)
            setTextColor(R.id.notif_big_line_badge, badgeColor)
            setTextViewText(R.id.notif_big_phase_label, phaseLabel)
            setTextViewText(R.id.notif_big_headsign, headsignLine)
            setViewVisibility(R.id.notif_big_headsign, if (headsignLine.isNotBlank()) View.VISIBLE else View.GONE)
            setTextViewText(R.id.notif_big_countdown, countdownText)
            setTextColor(R.id.notif_big_countdown, countdownColor)
            setTextViewText(R.id.notif_big_countdown_caption, countdownCaption)
            setTextViewText(R.id.notif_big_stop_primary, bigStopPrimary)
            setTextViewText(R.id.notif_big_stop_secondary, bigStopSecondary)
            setViewVisibility(R.id.notif_big_progress, if (showProgress) View.VISIBLE else View.GONE)
            if (showProgress) {
                setProgressBar(R.id.notif_big_progress, progressMax, progressCur, false)
            }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_transit)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(collapsedViews)
            .setCustomBigContentView(expandedViews)
            .setContentTitle("${payload.lineLabel} • $countdownText")
            .setContentText(collapsedStopText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSortKey("0000")
            .setColor(0xFF0099FF.toInt())
            .setShowWhen(false)
            .setContentIntent(openAppIntent)

        if (!effectivelyBoarded) {
            builder.addAction(0, trStatic("Nastoupil jsem", "I boarded"), boardedIntent)
        }
        if (payload.upcomingLegs.isNotEmpty()) {
            builder.addAction(0, trStatic("Další spoj →", "Next leg →"), nextLegIntent)
        }
        builder.addAction(0, trStatic("Změnit výstup", "Change exit"), changeExitIntent)
        builder.addAction(0, trStatic("Ukončit", "Stop"), stopIntent)

        return builder.build()
    }

    @SuppressLint("MissingPermission")
    private fun maybeTriggerAlightingVibration() {
        if (alightingAlertSent) return
        if (!getPrefs().getBoolean("vibrate_before_alighting", true)) return
        alightingAlertSent = true
        try {
            val pattern = longArrayOf(0L, 180L, 140L, 260L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Vibrator::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(pattern, -1)
                }
            }
            Log.i(TAG, "Triggered pre-alighting vibration alert")
        } catch (_: Exception) {
        }
    }

    private fun formatDelayShort(delaySec: Int?): String? {
        if (delaySec == null) return null
        val mins = (delaySec / 60.0).roundToInt()
        return when {
            mins >= 1 -> "+$mins min"
            mins <= -1 -> "$mins min"
            else -> trStatic("VČAS", "ON TIME")
        }
    }

    private fun formatCountdown(totalSeconds: Long): String {
        val h = totalSeconds / 3600L
        val m = (totalSeconds % 3600L) / 60L
        val s = totalSeconds % 60L
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }
}
