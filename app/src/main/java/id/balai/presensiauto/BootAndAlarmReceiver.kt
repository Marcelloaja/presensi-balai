package id.balai.presensiauto

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class BootAndAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        when (intent.action) {
            ACTION_WINDOW_START -> {
                if (prefs.automationEnabled && !prefs.isDoneToday() && LocationMath.isWithinSchedule(prefs)) {
                    val svc = Intent(context, AttendanceMonitorService::class.java).apply {
                        action = AttendanceMonitorService.ACTION_START_MONITOR
                    }
                    ContextCompat.startForegroundService(context, svc)
                }
                scheduleAlarms(context)
            }

            ACTION_WINDOW_STOP -> {
                val svc = Intent(context, AttendanceMonitorService::class.java).apply {
                    action = AttendanceMonitorService.ACTION_STOP_MONITOR
                }
                context.startService(svc)
                scheduleAlarms(context)
            }

            else -> {
                // Re-register geofence & morning alarms after reboot or time change.
                GeofenceHelper.syncGeofence(context)
                scheduleAlarms(context)
                if (prefs.automationEnabled && !prefs.isDoneToday() && LocationMath.isWithinSchedule(prefs)) {
                    val svc = Intent(context, AttendanceMonitorService::class.java).apply {
                        action = AttendanceMonitorService.ACTION_START_MONITOR
                    }
                    ContextCompat.startForegroundService(context, svc)
                }
            }
        }
    }

    companion object {
        const val ACTION_WINDOW_START = "id.balai.presensiauto.ACTION_WINDOW_START"
        const val ACTION_WINDOW_STOP = "id.balai.presensiauto.ACTION_WINDOW_STOP"

        fun scheduleAlarms(context: Context) {
            val prefs = Prefs(context)
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

            val startPi = PendingIntent.getBroadcast(
                context,
                3001,
                Intent(context, BootAndAlarmReceiver::class.java).setAction(ACTION_WINDOW_START),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val stopPi = PendingIntent.getBroadcast(
                context,
                3002,
                Intent(context, BootAndAlarmReceiver::class.java).setAction(ACTION_WINDOW_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (!prefs.automationEnabled) {
                am.cancel(startPi)
                am.cancel(stopPi)
                return
            }

            val now = LocalDateTime.now()
            val startTrigger = nextOccurrence(now, prefs.startHour, prefs.startMinute, prefs.workdaysOnly)
            val stopTime = LocalTime.of(prefs.endHour, prefs.endMinute).plusMinutes(1)
            val stopTrigger = nextOccurrence(now, stopTime.hour, stopTime.minute, prefs.workdaysOnly)

            am.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                startTrigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                startPi
            )
            am.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                stopTrigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                stopPi
            )
        }

        private fun nextOccurrence(
            now: LocalDateTime,
            hour: Int,
            minute: Int,
            workdaysOnly: Boolean
        ): LocalDateTime {
            var candidate = now.toLocalDate().atTime(hour, minute)
            if (!candidate.isAfter(now)) {
                candidate = candidate.plusDays(1)
            }
            if (workdaysOnly) {
                while (candidate.dayOfWeek == DayOfWeek.SATURDAY ||
                    candidate.dayOfWeek == DayOfWeek.SUNDAY
                ) {
                    candidate = candidate.plusDays(1)
                }
            }
            return candidate
        }
    }
}
