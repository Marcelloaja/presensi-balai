package id.balai.presensiauto

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class AttendanceLogEntry(
    val timestamp: String,
    val outcome: String,
    val detail: String
)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("presensi_balai_prefs", Context.MODE_PRIVATE)

    var fullName: String
        get() = sp.getString("full_name", "Marcello Ilham") ?: "Marcello Ilham"
        set(value) = sp.edit().putString("full_name", value.trim()).apply()

    var automationEnabled: Boolean
        get() = sp.getBoolean("automation_enabled", true)
        set(value) = sp.edit().putBoolean("automation_enabled", value).apply()

    var startHour: Int
        get() = sp.getInt("start_hour", 6)
        set(value) = sp.edit().putInt("start_hour", value.coerceIn(0, 23)).apply()

    var startMinute: Int
        get() = sp.getInt("start_minute", 0)
        set(value) = sp.edit().putInt("start_minute", value.coerceIn(0, 59)).apply()

    var endHour: Int
        get() = sp.getInt("end_hour", 7)
        set(value) = sp.edit().putInt("end_hour", value.coerceIn(0, 23)).apply()

    var endMinute: Int
        get() = sp.getInt("end_minute", 30)
        set(value) = sp.edit().putInt("end_minute", value.coerceIn(0, 59)).apply()

    var workdaysOnly: Boolean
        get() = sp.getBoolean("workdays_only", true)
        set(value) = sp.edit().putBoolean("workdays_only", value).apply()

    var officeLat: Double
        get() = java.lang.Double.longBitsToDouble(
            sp.getLong("office_lat_bits", java.lang.Double.doubleToRawLongBits(DEFAULT_LAT))
        )
        set(value) = sp.edit().putLong("office_lat_bits", java.lang.Double.doubleToRawLongBits(value)).apply()

    var officeLng: Double
        get() = java.lang.Double.longBitsToDouble(
            sp.getLong("office_lng_bits", java.lang.Double.doubleToRawLongBits(DEFAULT_LNG))
        )
        set(value) = sp.edit().putLong("office_lng_bits", java.lang.Double.doubleToRawLongBits(value)).apply()

    var radiusMeters: Float
        get() = sp.getFloat("radius_meters", 90f)
        set(value) = sp.edit().putFloat("radius_meters", value.coerceIn(30f, 300f)).apply()

    // Allows confirming the "Di Luar Area Kantor" prompt only when distance is still within a close threshold.
    var autoConfirmNearOffice: Boolean
        get() = sp.getBoolean("auto_confirm_near", true)
        set(value) = sp.edit().putBoolean("auto_confirm_near", value).apply()

    var maxAutoConfirmMeters: Float
        get() = sp.getFloat("max_auto_confirm_meters", 110f)
        set(value) = sp.edit().putFloat("max_auto_confirm_meters", value.coerceIn(50f, 250f)).apply()

    var lastSuccessDate: String
        get() = sp.getString("last_success_date", "") ?: ""
        set(value) = sp.edit().putString("last_success_date", value).apply()

    var lastSuccessSummary: String
        get() = sp.getString("last_success_summary", "") ?: ""
        set(value) = sp.edit().putString("last_success_summary", value).apply()

    fun isDoneToday(): Boolean = lastSuccessDate == LocalDate.now().toString()

    fun markDoneToday(summary: String) {
        sp.edit()
            .putString("last_success_date", LocalDate.now().toString())
            .putString("last_success_summary", summary)
            .apply()
    }

    fun clearTodayFlag() {
        sp.edit()
            .remove("last_success_date")
            .remove("last_success_summary")
            .apply()
    }

    fun appendLog(entry: AttendanceLogEntry) {
        val current = getLogs().toMutableList()
        current.add(0, entry)
        val trimmed = current.take(25)
        val arr = JSONArray()
        trimmed.forEach {
            arr.put(
                JSONObject().apply {
                    put("timestamp", it.timestamp)
                    put("outcome", it.outcome)
                    put("detail", it.detail)
                }
            )
        }
        sp.edit().putString("logs_json", arr.toString()).apply()
    }

    fun getLogs(): List<AttendanceLogEntry> {
        val raw = sp.getString("logs_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        AttendanceLogEntry(
                            timestamp = obj.optString("timestamp"),
                            outcome = obj.optString("outcome"),
                            detail = obj.optString("detail")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearLogs() {
        sp.edit().remove("logs_json").apply()
    }

    companion object {
        const val TARGET_URL =
            "https://script.google.com/macros/s/AKfycbzEHP3LuRrynJcCGzkdhK-M5Ms89ucfPddCRzdOo5OO0UfES3nKRLB5kynHWlHEKTCgzw/exec"
        const val DEFAULT_LAT = -7.288780
        const val DEFAULT_LNG = 112.784820
    }
}
