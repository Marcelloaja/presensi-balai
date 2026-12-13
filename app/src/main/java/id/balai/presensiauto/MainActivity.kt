package id.balai.presensiauto

import android.Manifest
import android.annotation.SuppressLint
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.balai.presensiauto.ui.theme.AppColors
import id.balai.presensiauto.ui.theme.PresensiBalaiTheme
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private var openWebFromIntent by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openWebFromIntent = intent?.getBooleanExtra(EXTRA_OPEN_WEB, false) == true

        Notifier.ensureChannels(this)
        val prefs = Prefs(this)
        if (prefs.automationEnabled) {
            GeofenceHelper.syncGeofence(this)
            BootAndAlarmReceiver.scheduleAlarms(this)
        }

        setContent {
            PresensiBalaiTheme {
                PresensiScreen(
                    initialOpenWeb = openWebFromIntent,
                    onConsumeOpenWeb = { openWebFromIntent = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_WEB, false)) {
            openWebFromIntent = true
        }
    }

    companion object {
        const val EXTRA_OPEN_WEB = "extra_open_web"
    }
}

@Composable
private fun PresensiScreen(
    initialOpenWeb: Boolean,
    onConsumeOpenWeb: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val monitorState by MonitorStateHolder.state.collectAsState()

    var hasFine by remember { mutableStateOf(XiaomiHelper.hasFineLocation(context)) }
    var hasBg by remember { mutableStateOf(XiaomiHelper.hasBackgroundLocation(context)) }
    var hasNotif by remember { mutableStateOf(XiaomiHelper.hasNotificationsPermission(context)) }
    var ignoringBattery by remember { mutableStateOf(XiaomiHelper.isIgnoringBatteryOptimizations(context)) }

    var automationEnabled by remember { mutableStateOf(prefs.automationEnabled) }
    var fullName by remember { mutableStateOf(prefs.fullName) }
    var startHour by remember { mutableIntStateOf(prefs.startHour) }
    var startMinute by remember { mutableIntStateOf(prefs.startMinute) }
    var endHour by remember { mutableIntStateOf(prefs.endHour) }
    var endMinute by remember { mutableIntStateOf(prefs.endMinute) }
    var workdaysOnly by remember { mutableStateOf(prefs.workdaysOnly) }
    var officeLat by remember { mutableStateOf(prefs.officeLat) }
    var officeLng by remember { mutableStateOf(prefs.officeLng) }
    var radiusMeters by remember { mutableFloatStateOf(prefs.radiusMeters) }
    var autoConfirmNear by remember { mutableStateOf(prefs.autoConfirmNearOffice) }

    var isDoneToday by remember { mutableStateOf(prefs.isDoneToday()) }
    var lastSummary by remember { mutableStateOf(prefs.lastSuccessSummary) }
    var logs by remember { mutableStateOf(prefs.getLogs()) }

    var dryRunRunning by remember { mutableStateOf(false) }
    var dryRunStatus by remember { mutableStateOf<String?>(null) }
    var showWebModal by remember { mutableStateOf(false) }
    var showMapModal by remember { mutableStateOf(false) }

    LaunchedEffect(initialOpenWeb) {
        if (initialOpenWeb) {
            showWebModal = true
            onConsumeOpenWeb()
        }
    }

    fun refreshStatus() {
        hasFine = XiaomiHelper.hasFineLocation(context)
        hasBg = XiaomiHelper.hasBackgroundLocation(context)
        hasNotif = XiaomiHelper.hasNotificationsPermission(context)
        ignoringBattery = XiaomiHelper.isIgnoringBatteryOptimizations(context)
        isDoneToday = prefs.isDoneToday()
        lastSummary = prefs.lastSuccessSummary
        logs = prefs.getLogs()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStatus()
                if (prefs.automationEnabled && XiaomiHelper.hasBackgroundLocation(context)) {
                    GeofenceHelper.syncGeofence(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val fineLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshStatus()
        if (XiaomiHelper.hasBackgroundLocation(context)) {
            GeofenceHelper.syncGeofence(context)
        }
    }

    val bgLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshStatus()
        if (XiaomiHelper.hasBackgroundLocation(context)) {
            GeofenceHelper.syncGeofence(context)
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshStatus()
    }

    if (showWebModal) {
        InteractiveWebOverlay(onClose = {
            showWebModal = false
            refreshStatus()
        })
        return
    }

    if (showMapModal) {
        MapPickerOverlay(
            initialLat = officeLat,
            initialLng = officeLng,
            initialRadiusMeters = radiusMeters,
            onApply = { newLat, newLng, newRadius ->
                officeLat = newLat
                officeLng = newLng
                radiusMeters = newRadius
                prefs.officeLat = newLat
                prefs.officeLng = newLng
                prefs.radiusMeters = newRadius
                showMapModal = false
                GeofenceHelper.syncGeofence(context) { _, msg ->
                    scope.launch {
                        snackbarHostState.showSnackbar("Titik & radius (${newRadius.roundToInt()} m) disimpan. $msg")
                    }
                }
            },
            onClose = { showMapModal = false }
        )
        return
    }

    val allCorePermissionsReady = hasFine && hasBg && hasNotif && ignoringBattery

    Scaffold(
        containerColor = AppColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            // Top bar uses solid deep navy for outdoor contrast and clear identity anchor.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppColors.PrimaryNavy)
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Column {
                    Text(
                        text = "Presensi Balai",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Balai Bahasa Provinsi Jawa Timur (Batas 07:30)",
                        color = Color(0xFFDBEAFE),
                        fontSize = 13.sp
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Focal point: Hero status & live monitoring controls.
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.Surface,
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val (chipBg, chipFg, chipLabel, isOkState) = when {
                            isDoneToday -> Quad(AppColors.SuccessBg, AppColors.SuccessText, "Sudah Absen Hari Ini", true)
                            monitorState.isMonitoring -> Quad(AppColors.SuccessBg, AppColors.SuccessText, "Memantau GPS Aktif", true)
                            !allCorePermissionsReady -> Quad(AppColors.WarnBg, AppColors.WarnText, "Izin Belum Lengkap", false)
                            automationEnabled -> Quad(AppColors.SuccessBg, AppColors.SuccessText, "Siap Otomatis Pagi", true)
                            else -> Quad(AppColors.WarnBg, AppColors.WarnText, "Otomatis Nonaktif", false)
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = chipBg
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isOkState) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                                        contentDescription = chipLabel,
                                        tint = chipFg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = chipLabel,
                                        color = chipFg,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (isDoneToday) {
                                lastSummary.ifBlank { "Presensi masuk hari ini sudah tercatat." }
                            } else {
                                monitorState.phaseText
                            },
                            style = MaterialTheme.typography.titleMedium
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            MetricColumn(
                                label = "Jadwal Pagi",
                                value = "%02d:%02d - %02d:%02d".format(startHour, startMinute, endHour, endMinute),
                                modifier = Modifier.weight(1f)
                            )
                            MetricColumn(
                                label = "Jarak ke Balai",
                                value = monitorState.distanceMeters?.let {
                                    "${it.roundToInt()} m (akurasi ${monitorState.accuracyMeters?.roundToInt() ?: 0} m)"
                                } ?: "Belum dibaca",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (dryRunRunning) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = AppColors.AccentTeal
                            )
                        }

                        if (dryRunStatus != null) {
                            Text(
                                text = dryRunStatus ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextPrimary
                            )
                        }

                        Button(
                            onClick = {
                                if (!hasFine) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Izinkan lokasi akurat terlebih dahulu di daftar bawah.")
                                    }
                                    return@Button
                                }
                                if (monitorState.isMonitoring) {
                                    context.startService(
                                        Intent(context, AttendanceMonitorService::class.java)
                                            .setAction(AttendanceMonitorService.ACTION_STOP_MONITOR)
                                    )
                                } else {
                                    val svc = Intent(context, AttendanceMonitorService::class.java)
                                        .setAction(AttendanceMonitorService.ACTION_START_MANUAL_MONITOR)
                                    ContextCompat.startForegroundService(context, svc)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (monitorState.isMonitoring) AppColors.PrimaryNavy else AppColors.AccentTeal,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (monitorState.isMonitoring) {
                                    "Hentikan Pemantauan GPS"
                                } else {
                                    "Mulai Pantau GPS Sekarang"
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (dryRunRunning) return@OutlinedButton
                                    dryRunRunning = true
                                    dryRunStatus = "Menguji muat halaman & dropdown nama..."
                                    AttendanceWebRunner.run(
                                        context = context,
                                        targetName = fullName,
                                        mode = RunnerMode.DRY_RUN,
                                        allowOutOfRangeConfirm = false,
                                        onStatusUpdate = { msg -> dryRunStatus = msg },
                                        onComplete = { outcome ->
                                            dryRunRunning = false
                                            dryRunStatus = when (outcome) {
                                                is WebAutomationOutcome.DryRunReady ->
                                                    "Tes berhasil: nama '${outcome.selectedName}' ditemukan dan siap klik otomatis (belum dikirim)."
                                                is WebAutomationOutcome.NeedsUserAction ->
                                                    "${outcome.title}: ${outcome.detail}"
                                                is WebAutomationOutcome.Failure ->
                                                    "Tes gagal: ${outcome.reason}"
                                                else -> "Tes selesai."
                                            }
                                        }
                                    )
                                },
                                enabled = !dryRunRunning,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Tes Kering")
                            }

                            OutlinedButton(
                                onClick = { showWebModal = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Buka Web")
                            }
                        }
                    }
                }

                // Section 2: Xiaomi Redmi Note 12 Pro permission readiness list.
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.Surface,
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Kesiapan HP (Xiaomi Redmi Note 12 Pro)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Aktifkan semua izin di bawah agar GPS tetap membaca lokasi saat HP di dalam saku.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        PermissionRow(
                            title = "Lokasi Akurat",
                            subtitle = if (hasFine) "Sudah aktif" else "Wajib untuk membaca jarak ke balai",
                            granted = hasFine,
                            actionLabel = if (hasFine) "Aktif" else "Izinkan",
                            onClick = {
                                fineLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        )
                        HorizontalDivider(color = AppColors.Border)

                        PermissionRow(
                            title = "Lokasi Sepanjang Waktu",
                            subtitle = if (hasBg) "Sudah aktif" else "Pilih 'Izinkan sepanjang waktu' di Setelan",
                            granted = hasBg,
                            actionLabel = if (hasBg) "Aktif" else "Atur",
                            onClick = {
                                if (!hasFine) {
                                    fineLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                                }
                            }
                        )
                        HorizontalDivider(color = AppColors.Border)

                        PermissionRow(
                            title = "Notifikasi Hasil",
                            subtitle = if (hasNotif) "Sudah aktif" else "Menampilkan status berhasil atau gagal",
                            granted = hasNotif,
                            actionLabel = if (hasNotif) "Aktif" else "Izinkan",
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        )
                        HorizontalDivider(color = AppColors.Border)

                        PermissionRow(
                            title = "Penghemat Baterai",
                            subtitle = if (ignoringBattery) "Tanpa pembatasan" else "Ubah ke 'Tidak ada pembatasan'",
                            granted = ignoringBattery,
                            actionLabel = if (ignoringBattery) "Aktif" else "Atur",
                            onClick = { XiaomiHelper.openBatteryOptimizationSettings(context) }
                        )
                        HorizontalDivider(color = AppColors.Border)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { XiaomiHelper.openMiuiAutostart(context) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Autostart MIUI", fontSize = 13.sp)
                            }
                            OutlinedButton(
                                onClick = { XiaomiHelper.openMiuiOtherPermissions(context) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Izin Pop-up MIUI", fontSize = 13.sp)
                            }
                        }
                    }
                }

                // Section 3: Automation settings.
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.Surface,
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Pengaturan Otomatis",
                            style = MaterialTheme.typography.titleMedium
                        )

                        SwitchRow(
                            label = "Aktifkan Otomatis Pagi",
                            description = "Bangun otomatis pada jam jadwal untuk memantau tiba di balai.",
                            checked = automationEnabled,
                            onCheckedChange = { automationEnabled = it }
                        )

                        Column {
                            Text(
                                text = "Nama Lengkap (sesuai daftar web)",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = fullName,
                                onValueChange = { fullName = it },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        SwitchRow(
                            label = "Hanya Hari Kerja (Senin - Jumat)",
                            description = "Nonaktif di hari Sabtu dan Minggu.",
                            checked = workdaysOnly,
                            onCheckedChange = { workdaysOnly = it }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    TimePickerDialog(
                                        context,
                                        { _, h, m ->
                                            startHour = h
                                            startMinute = m
                                        },
                                        startHour,
                                        startMinute,
                                        true
                                    ).show()
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Mulai: %02d:%02d".format(startHour, startMinute))
                            }

                            OutlinedButton(
                                onClick = {
                                    TimePickerDialog(
                                        context,
                                        { _, h, m ->
                                            endHour = h
                                            endMinute = m
                                        },
                                        endHour,
                                        endMinute,
                                        true
                                    ).show()
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Batas: %02d:%02d".format(endHour, endMinute))
                            }
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Radius Deteksi Balai",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "${radiusMeters.roundToInt()} meter",
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AppColors.AccentTeal,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                            Slider(
                                value = radiusMeters,
                                onValueChange = { radiusMeters = it },
                                valueRange = 40f..250f,
                                colors = SliderDefaults.colors(
                                    thumbColor = AppColors.AccentTeal,
                                    activeTrackColor = AppColors.AccentTeal
                                )
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Titik pusat: %.6f, %.6f (disarankan radius 80-100 m saat hujan).",
                                    officeLat,
                                    officeLng
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { showMapModal = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Atur Titik & Radius di Peta")
                            }
                        }

                        SwitchRow(
                            label = "Lanjut otomatis jika jarak <= 110 m",
                            description = "Menekan 'Tetap Lanjutkan Presensi' jika akurasi GPS terpantul saat hujan.",
                            checked = autoConfirmNear,
                            onCheckedChange = { autoConfirmNear = it }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    prefs.automationEnabled = automationEnabled
                                    prefs.fullName = fullName
                                    prefs.startHour = startHour
                                    prefs.startMinute = startMinute
                                    prefs.endHour = endHour
                                    prefs.endMinute = endMinute
                                    prefs.workdaysOnly = workdaysOnly
                                    prefs.officeLat = officeLat
                                    prefs.officeLng = officeLng
                                    prefs.radiusMeters = radiusMeters
                                    prefs.autoConfirmNearOffice = autoConfirmNear

                                    BootAndAlarmReceiver.scheduleAlarms(context)
                                    GeofenceHelper.syncGeofence(context) { _, msg ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Pengaturan disimpan. $msg")
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.PrimaryNavy,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text("Simpan Pengaturan")
                            }

                            if (isDoneToday) {
                                OutlinedButton(
                                    onClick = {
                                        prefs.clearTodayFlag()
                                        refreshStatus()
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Status hari ini direset untuk uji coba.")
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Reset")
                                }
                            }
                        }
                    }
                }

                // Section 4: Real activity history with explicit empty state.
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppColors.Surface,
                    border = BorderStroke(1.dp, AppColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Riwayat Presensi Otomatis",
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (logs.isNotEmpty()) {
                                TextButton(onClick = {
                                    prefs.clearLogs()
                                    refreshStatus()
                                }) {
                                    Text("Hapus", color = AppColors.ErrorText)
                                }
                            }
                        }

                        if (logs.isEmpty()) {
                            Text(
                                text = "Belum ada riwayat presensi otomatis. Jalankan Tes Kering untuk memastikan halaman dan nama Anda termuat dengan benar.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            logs.forEachIndexed { idx, entry ->
                                if (idx > 0) HorizontalDivider(color = AppColors.Border)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = entry.outcome,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = entry.timestamp,
                                            style = TextStyle(
                                                fontSize = 12.sp,
                                                color = AppColors.TextSecondary,
                                                fontFeatureSettings = "tnum"
                                            )
                                        )
                                    }
                                    if (entry.detail.isNotBlank()) {
                                        Text(
                                            text = entry.detail,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary,
                fontFeatureSettings = "tnum"
            )
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (granted) AppColors.SuccessBg else AppColors.WarnBg,
                contentColor = if (granted) AppColors.SuccessText else AppColors.WarnText
            ),
            border = BorderStroke(
                1.dp,
                if (granted) AppColors.SuccessText.copy(alpha = 0.25f) else AppColors.WarnText.copy(alpha = 0.35f)
            ),
            modifier = Modifier.height(44.dp)
        ) {
            Text(actionLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(text = description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun InteractiveWebOverlay(onClose: () -> Unit) {
    BackHandler { onClose() }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Surface)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.PrimaryNavy)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Tutup halaman web",
                        tint = Color.White
                    )
                }
                Text(
                    text = "Presensi Magang Kemnaker",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            IconButton(onClick = {
                isLoading = true
                webViewRef?.reload()
            }) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Muat ulang halaman",
                    tint = Color.White
                )
            }
        }

        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = AppColors.AccentTeal
            )
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    AttendanceWebRunner.configureWebView(this)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            isLoading = false
                        }
                    }
                    loadUrl(Prefs.TARGET_URL)
                    webViewRef = this
                }
            }
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
