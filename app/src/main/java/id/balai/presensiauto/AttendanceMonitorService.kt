package id.balai.presensiauto

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class MonitorUiState(
    val isMonitoring: Boolean = false,
    val isSubmitting: Boolean = false,
    val phaseText: String = "Menunggu jadwal",
    val distanceMeters: Float? = null,
    val accuracyMeters: Float? = null
)

object MonitorStateHolder {
    private val _state = MutableStateFlow(MonitorUiState())
    val state: StateFlow<MonitorUiState> = _state.asStateFlow()

    fun update(transform: (MonitorUiState) -> MonitorUiState) {
        _state.value = transform(_state.value)
    }
}

class AttendanceMonitorService : Service() {

    private lateinit var prefs: Prefs
    private lateinit var fusedClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var cancelWebRunner: (() -> Unit)? = null

    private var isSubmitting = false
    private var highAccuracyMode = false
    private var retryCount = 0
    private var lastAttemptMillis = 0L
    private var ignoreScheduleForManualTest = false

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_MONITOR -> {
                stopAllAndExit()
                return START_NOT_STICKY
            }

            ACTION_ATTEMPT_NOW -> {
                startForegroundSafe("Mengirim presensi...", "Membuka halaman presensi")
                triggerWebSubmission(currentDistance = MonitorStateHolder.state.value.distanceMeters ?: 0f)
                return START_NOT_STICKY
            }

            ACTION_START_MANUAL_MONITOR -> {
                ignoreScheduleForManualTest = true
                startForegroundSafe("Pemantauan aktif (uji coba)", "Membaca posisi GPS...")
                beginLocationUpdates(highAccuracy = true)
                return START_STICKY
            }

            else -> {
                ignoreScheduleForManualTest = false
                if (prefs.isDoneToday()) {
                    stopAllAndExit()
                    return START_NOT_STICKY
                }
                startForegroundSafe(
                    "Memantau lokasi Balai (${LocationMath.formatWindow(prefs)})",
                    "Menunggu Anda masuk radius ${prefs.radiusMeters.toInt()} m"
                )
                beginLocationUpdates(highAccuracy = false)
                return START_STICKY
            }
        }
    }

    private fun startForegroundSafe(title: String, text: String) {
        val hasLocation = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        if (!hasLocation) {
            Notifier.notifyResult(
                this,
                "Izin Lokasi Belum Aktif",
                "Aktifkan izin lokasi di aplikasi Presensi Balai agar absen otomatis bisa berjalan.",
                openWebOnTap = false
            )
            stopSelf()
            return
        }

        startForeground(Notifier.MONITOR_NOTIF_ID, Notifier.buildMonitorNotification(this, title, text))
        MonitorStateHolder.update {
            it.copy(isMonitoring = true, phaseText = text)
        }
    }

    @SuppressLint("MissingPermission")
    private fun beginLocationUpdates(highAccuracy: Boolean) {
        stopLocationUpdatesOnly()
        highAccuracyMode = highAccuracy

        val priority = if (highAccuracy) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }
        val intervalMs = if (highAccuracy) 8_000L else 20_000L

        val request = LocationRequest.Builder(priority, intervalMs)
            .setMinUpdateIntervalMillis(5_000L)
            .build()

        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                onNewLocation(loc.latitude, loc.longitude, loc.accuracy)
            }
        }
        locationCallback = cb
        fusedClient.requestLocationUpdates(request, cb, Looper.getMainLooper())
    }

    private fun onNewLocation(lat: Double, lng: Double, accuracy: Float) {
        if (!ignoreScheduleForManualTest && !LocationMath.isWithinSchedule(prefs)) {
            stopAllAndExit()
            return
        }
        if (prefs.isDoneToday()) {
            stopAllAndExit()
            return
        }

        val distance = LocationMath.distanceMeters(lat, lng, prefs.officeLat, prefs.officeLng)
        val distText = "${distance.roundToInt()} m (akurasi ${accuracy.roundToInt()} m)"
        MonitorStateHolder.update {
            it.copy(
                isMonitoring = true,
                distanceMeters = distance,
                accuracyMeters = accuracy,
                phaseText = if (isSubmitting) "Mengirim presensi..." else "Jarak ke balai: $distText"
            )
        }

        val notif = Notifier.buildMonitorNotification(
            this,
            "Memantau lokasi Balai",
            "Jarak: $distText"
        )
        startForeground(Notifier.MONITOR_NOTIF_ID, notif)

        // Switch to high accuracy as soon as the user gets close to the balai.
        if (!highAccuracyMode && distance <= 450f) {
            beginLocationUpdates(highAccuracy = true)
        } else if (highAccuracyMode && distance > 800f && !ignoreScheduleForManualTest) {
            beginLocationUpdates(highAccuracy = false)
        }

        if (isSubmitting) return

        val nowMs = System.currentTimeMillis()
        if (nowMs - lastAttemptMillis < 30_000L) return

        val insideRadius = distance <= prefs.radiusMeters && accuracy <= 90f
        if (insideRadius) {
            triggerWebSubmission(distance)
        }
    }

    private fun triggerWebSubmission(currentDistance: Float) {
        if (isSubmitting) return
        isSubmitting = true
        lastAttemptMillis = System.currentTimeMillis()
        MonitorStateHolder.update {
            it.copy(isSubmitting = true, phaseText = "Sudah di area balai, mengirim presensi...")
        }

        val allowOutOfRange = prefs.autoConfirmNearOffice &&
            currentDistance <= prefs.maxAutoConfirmMeters

        cancelWebRunner = AttendanceWebRunner.run(
            context = this,
            targetName = prefs.fullName,
            mode = RunnerMode.AUTO_MASUK,
            allowOutOfRangeConfirm = allowOutOfRange,
            onStatusUpdate = { msg ->
                MonitorStateHolder.update { it.copy(phaseText = msg) }
                startForeground(
                    Notifier.MONITOR_NOTIF_ID,
                    Notifier.buildMonitorNotification(this, "Memproses Presensi", msg)
                )
            },
            onComplete = { outcome ->
                isSubmitting = false
                handleOutcome(outcome)
            }
        )
    }

    private fun handleOutcome(outcome: WebAutomationOutcome) {
        when (outcome) {
            is WebAutomationOutcome.Success -> {
                val summary = "${outcome.title} (${LocationMath.nowLogTimestamp()})"
                prefs.markDoneToday(summary)
                prefs.appendLog(AttendanceLogEntry(LocationMath.nowLogTimestamp(), "Berhasil", outcome.detail))
                Notifier.notifyResult(this, outcome.title, outcome.detail, openWebOnTap = false)
                stopAllAndExit()
            }

            is WebAutomationOutcome.AlreadyDone -> {
                val summary = "${outcome.title} (${LocationMath.nowLogTimestamp()})"
                prefs.markDoneToday(summary)
                prefs.appendLog(AttendanceLogEntry(LocationMath.nowLogTimestamp(), "Sudah Tercatat", outcome.detail))
                Notifier.notifyResult(this, outcome.title, outcome.detail, openWebOnTap = false)
                stopAllAndExit()
            }

            is WebAutomationOutcome.NeedsUserAction -> {
                prefs.appendLog(AttendanceLogEntry(LocationMath.nowLogTimestamp(), outcome.title, outcome.detail))
                Notifier.notifyResult(
                    this,
                    "${outcome.title} - Perlu Tindakan",
                    outcome.detail,
                    openWebOnTap = true
                )
                stopAllAndExit()
            }

            is WebAutomationOutcome.Failure -> {
                retryCount++
                prefs.appendLog(
                    AttendanceLogEntry(
                        LocationMath.nowLogTimestamp(),
                        "Gagal (coba #$retryCount)",
                        outcome.reason
                    )
                )
                if (retryCount >= 4) {
                    Notifier.notifyResult(
                        this,
                        "Presensi Otomatis Gagal",
                        "${outcome.reason}. Tap notifikasi untuk absen manual.",
                        openWebOnTap = true
                    )
                    stopAllAndExit()
                } else {
                    MonitorStateHolder.update {
                        it.copy(
                            isSubmitting = false,
                            phaseText = "Gagal sementara (${outcome.reason}), mencoba lagi..."
                        )
                    }
                }
            }

            is WebAutomationOutcome.DryRunReady -> {
                // Dry run is only triggered from MainActivity directly.
                stopAllAndExit()
            }
        }
    }

    private fun stopLocationUpdatesOnly() {
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        locationCallback = null
    }

    private fun stopAllAndExit() {
        stopLocationUpdatesOnly()
        cancelWebRunner?.invoke()
        cancelWebRunner = null
        isSubmitting = false
        MonitorStateHolder.update {
            MonitorUiState(isMonitoring = false, isSubmitting = false, phaseText = "Tidak aktif")
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopLocationUpdatesOnly()
        cancelWebRunner?.invoke()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_MONITOR = "id.balai.presensiauto.START_MONITOR"
        const val ACTION_START_MANUAL_MONITOR = "id.balai.presensiauto.START_MANUAL_MONITOR"
        const val ACTION_STOP_MONITOR = "id.balai.presensiauto.STOP_MONITOR"
        const val ACTION_ATTEMPT_NOW = "id.balai.presensiauto.ATTEMPT_NOW"
    }
}
