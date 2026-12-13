package id.balai.presensiauto

import android.location.Location
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object LocationMath {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val logFormatter = DateTimeFormatter.ofPattern("dd MMM HH:mm:ss")

    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lng1, lat2, lng2, out)
        return out[0]
    }

    fun isWithinSchedule(prefs: Prefs, now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (prefs.workdaysOnly) {
            val day = now.dayOfWeek
            if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) return false
        }
        val current = now.toLocalTime()
        val start = LocalTime.of(prefs.startHour, prefs.startMinute)
        val end = LocalTime.of(prefs.endHour, prefs.endMinute)
        return !current.isBefore(start) && !current.isAfter(end)
    }

    fun formatWindow(prefs: Prefs): String {
        val start = LocalTime.of(prefs.startHour, prefs.startMinute).format(timeFormatter)
        val end = LocalTime.of(prefs.endHour, prefs.endMinute).format(timeFormatter)
        return "$start - $end"
    }

    fun nowLogTimestamp(): String = LocalDateTime.now().format(logFormatter)
}
