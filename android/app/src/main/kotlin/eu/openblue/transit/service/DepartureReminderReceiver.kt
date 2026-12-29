package eu.openblue.transit.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import eu.openblue.transit.MainActivity
import eu.openblue.transit.R
import java.util.Calendar

/**
 * Fires a high-priority "Time to leave!" notification before a scheduled transit departure.
 */
class DepartureReminderReceiver : BroadcastReceiver() {
    companion object {
        private const val CH_ID = "departure_reminders"

        fun scheduleReminder(
            context: Context,
            fromStop: String,
            toStop: String,
            lineName: String,
            departureHHMM: String,
            leadMinutes: Int = 12
        ): String? {
            val parts = departureHHMM.split(":")
            if (parts.size < 2) return null
            val depH = parts[0].toIntOrNull() ?: return null
            val depM = parts[1].toIntOrNull() ?: return null

            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, depH)
                set(Calendar.MINUTE, depM)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis < System.currentTimeMillis() - 60_000L) {
                cal.add(Calendar.DAY_OF_MONTH, 1)
            }
            val triggerAt = (cal.timeInMillis - leadMinutes * 60_000L).coerceAtLeast(System.currentTimeMillis() + 5_000L)

            val intent = Intent(context, DepartureReminderReceiver::class.java).apply {
                putExtra("fromStop", fromStop)
                putExtra("toStop", toStop)
                putExtra("lineName", lineName)
                putExtra("departureHHMM", departureHHMM)
                putExtra("leadMinutes", leadMinutes)
            }
            val reqCode = (fromStop + departureHHMM).hashCode() and 0x7FFFFFFF
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }

            val remCal = Calendar.getInstance().apply { timeInMillis = triggerAt }
            return String.format("%02d:%02d", remCal.get(Calendar.HOUR_OF_DAY), remCal.get(Calendar.MINUTE))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val fromStop = intent.getStringExtra("fromStop") ?: "Zastávka"
        val toStop = intent.getStringExtra("toStop") ?: ""
        val lineName = intent.getStringExtra("lineName") ?: "Spoj"
        val dep = intent.getStringExtra("departureHHMM") ?: ""
        val lead = intent.getIntExtra("leadMinutes", 12)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ID, "Připomínky odchodu", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                }
            )
        }
        val openPi = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CH_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Čas vyrazit! $lineName v $dep")
            .setContentText("Za $lead min odjíždí ze zastávky $fromStop směr $toStop")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        nm.notify((fromStop + dep).hashCode() and 0x7FFFFFFF, notif)
    }
}

