package eu.openblue.transit.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import eu.openblue.transit.MainActivity
import eu.openblue.transit.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class AlightingAlarmState(
    val tripId: Long,
    val lineName: String,
    val stopName: String,
    val targetLat: Double,
    val targetLon: Double,
    val radiusMeters: Int = 1200,
    val distanceMeters: Int? = null,
    val triggered: Boolean = false
)

object AlightingAlarmController {
    private val _state = MutableStateFlow<AlightingAlarmState?>(null)
    val state: StateFlow<AlightingAlarmState?> = _state.asStateFlow()

    internal fun update(s: AlightingAlarmState?) {
        _state.value = s
    }

    fun start(
        context: Context,
        tripId: Long,
        lineName: String,
        stopName: String,
        targetLat: Double,
        targetLon: Double,
        radiusMeters: Int = 1200
    ) {
        val intent = Intent(context, AlightingAlarmService::class.java).apply {
            action = AlightingAlarmService.ACTION_START
            putExtra("tripId", tripId)
            putExtra("lineName", lineName)
            putExtra("stopName", stopName)
            putExtra("targetLat", targetLat)
            putExtra("targetLon", targetLon)
            putExtra("radiusMeters", radiusMeters.coerceIn(300, 5000))
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        val intent = Intent(context, AlightingAlarmService::class.java).apply {
            action = AlightingAlarmService.ACTION_STOP
        }
        context.startService(intent)
        _state.value = null
    }
}

class AlightingAlarmService : Service() {
    companion object {
        const val ACTION_START = "eu.openblue.transit.ALIGHT_ALARM_START"
        const val ACTION_STOP = "eu.openblue.transit.ALIGHT_ALARM_STOP"
        private const val CH_STATUS = "alighting_alarm_status"
        private const val CH_TRIGGER = "alighting_alarm_trigger"
        private const val NOTIF_ID = 4209
        private const val TRIGGER_ID = 4210
        private const val WAKE_RADIUS_METERS = 1200.0
    }

    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null
    private var currentState: AlightingAlarmState? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAlarmAndSelf()
            return START_NOT_STICKY
        }

        val tripId = intent?.getLongExtra("tripId", -1L) ?: -1L
        val lineName = intent?.getStringExtra("lineName") ?: "Spoj"
        val stopName = intent?.getStringExtra("stopName") ?: "Cíl"
        val lat = intent?.getDoubleExtra("targetLat", 0.0) ?: 0.0
        val lon = intent?.getDoubleExtra("targetLon", 0.0) ?: 0.0
        val radiusM = intent?.getIntExtra("radiusMeters", 1200)?.coerceIn(300, 5000) ?: 1200
        if (lat == 0.0 && lon == 0.0) {
            stopSelf()
            return START_NOT_STICKY
        }

        val st = AlightingAlarmState(tripId, lineName, stopName, lat, lon, radiusM, null, false)
        currentState = st
        AlightingAlarmController.update(st)
        startForeground(NOTIF_ID, buildStatusNotification(st))
        startGpsWatch()
        return START_STICKY
    }

    private fun startGpsWatch() {
        stopGpsWatch()
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return

        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        locationManager = lm
        val listener = object : LocationListener {
            override fun onLocationChanged(loc: Location) {
                val st = currentState ?: return
                val dist = distMeters(loc.latitude, loc.longitude, st.targetLat, st.targetLon)
                val updated = st.copy(distanceMeters = dist.roundToInt())
                currentState = updated
                AlightingAlarmController.update(updated)
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, buildStatusNotification(updated))

                if (!updated.triggered && dist <= updated.radiusMeters.toDouble()) {
                    val fired = updated.copy(triggered = true)
                    currentState = fired
                    AlightingAlarmController.update(fired)
                    triggerWakeAlarm(fired)
                }
            }
            @Deprecated("Deprecated in API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        locationListener = listener
        runCatching {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 4000L, 15f, listener, Looper.getMainLooper())
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 8000L, 25f, listener, Looper.getMainLooper())
            }
        }
    }

    private fun triggerWakeAlarm(st: AlightingAlarmState) {
        // Strong repeating vibration pattern
        runCatching {
            val pattern = longArrayOf(0, 600, 250, 600, 250, 900)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(pattern, -1)
                }
            }
        }

        val stopIntent = Intent(this, AlightingAlarmService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(this, 2, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val openPi = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notif = NotificationCompat.Builder(this, CH_TRIGGER)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Za chvíli vystupuješ: ${st.stopName}!")
            .setContentText("${st.lineName} | ${st.distanceMeters ?: 0} m do cílové zastávky")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Vypnout budík", stopPi)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(TRIGGER_ID, notif)
    }

    private fun buildStatusNotification(st: AlightingAlarmState): Notification {
        val stopIntent = Intent(this, AlightingAlarmService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(this, 3, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val distText = st.distanceMeters?.let {
            if (it >= 1000) String.format(java.util.Locale.US, "%.1f km", it / 1000.0) else "$it m"
        } ?: "Čekám na GPS…"
        return NotificationCompat.Builder(this, CH_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Hlídání výstupu: ${st.stopName}")
            .setContentText("${st.lineName} | Zbývá $distText (probudím 1,2 km předem)")
            .setOngoing(true)
            .addAction(0, "Zrušit", stopPi)
            .build()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CH_STATUS, "Hlídání výstupu", NotificationManager.IMPORTANCE_LOW)
        )
        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val triggerChannel = NotificationChannel(CH_TRIGGER, "Budík před výstupem", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            setSound(
                alarmSound,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
        }
        nm.createNotificationChannel(triggerChannel)
    }

    private fun stopGpsWatch() {
        locationListener?.let { l -> runCatching { locationManager?.removeUpdates(l) } }
        locationListener = null
    }

    private fun stopAlarmAndSelf() {
        stopGpsWatch()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(TRIGGER_ID)
        AlightingAlarmController.update(null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopGpsWatch()
        super.onDestroy()
    }

    private fun distMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))
    }
}

