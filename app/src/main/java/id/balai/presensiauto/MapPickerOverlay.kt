package id.balai.presensiauto

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import id.balai.presensiauto.ui.theme.AppColors
import java.util.Locale
import kotlin.math.roundToInt

private class MapJsBridge(
    private val onCoordinatesChanged: (Double, Double) -> Unit,
    private val onReady: () -> Unit,
    private val onMapError: (String) -> Unit
) {
    @JavascriptInterface
    fun updatePoint(lat: Double, lng: Double) {
        onCoordinatesChanged(lat, lng)
    }

    @JavascriptInterface
    fun notifyReady() {
        onReady()
    }

    @JavascriptInterface
    fun notifyError(message: String) {
        onMapError(message)
    }
}

@SuppressLint("SetJavaScriptEnabled", "MissingPermission")
@Composable
fun MapPickerOverlay(
    initialLat: Double,
    initialLng: Double,
    initialRadiusMeters: Float,
    onApply: (lat: Double, lng: Double, radiusMeters: Float) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var selectedLat by remember { mutableStateOf(initialLat) }
    var selectedLng by remember { mutableStateOf(initialLng) }
    var radiusMeters by remember { mutableFloatStateOf(initialRadiusMeters.coerceIn(40f, 250f)) }

    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var gpsStatus by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun pushToMap(lat: Double, lng: Double, radius: Float) {
        val r = radius.roundToInt()
        webViewRef?.post {
            webViewRef?.evaluateJavascript(
                String.format(Locale.US, "window.setTarget(%f, %f, %d);", lat, lng, r),
                null
            )
        }
    }

    fun pushRadiusOnly(radius: Float) {
        val r = radius.roundToInt()
        webViewRef?.post {
            webViewRef?.evaluateJavascript("window.setRadius($r);", null)
        }
    }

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
                        contentDescription = "Tutup peta",
                        tint = Color.White
                    )
                }
                Text(
                    text = "Titik & Radius Deteksi",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            TextButton(onClick = {
                selectedLat = Prefs.DEFAULT_LAT
                selectedLng = Prefs.DEFAULT_LNG
                radiusMeters = 90f
                gpsStatus = "Dikembalikan ke titik default Balai Bahasa (90 m)."
                pushToMap(selectedLat, selectedLng, radiusMeters)
            }) {
                Icon(
                    imageVector = Icons.Outlined.RestartAlt,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Default", color = Color.White, fontSize = 13.sp)
            }
        }

        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = AppColors.AccentTeal
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        // OSM tile servers reject empty/Dalvik agents; provide an explicit app agent.
                        settings.userAgentString = "PresensiBalai/1.0 (Android)"

                        addJavascriptInterface(
                            MapJsBridge(
                                onCoordinatesChanged = { lat, lng ->
                                    mainHandler.post {
                                        selectedLat = lat
                                        selectedLng = lng
                                    }
                                },
                                onReady = {
                                    mainHandler.post {
                                        isLoading = false
                                        loadError = null
                                    }
                                },
                                onMapError = { msg ->
                                    mainHandler.post {
                                        isLoading = false
                                        loadError = msg
                                    }
                                }
                            ),
                            "MapBridge"
                        )

                        webViewClient = object : WebViewClient() {
                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    isLoading = false
                                    loadError = error?.description?.toString() ?: "Gagal memuat peta."
                                }
                            }
                        }

                        loadDataWithBaseURL(
                            "https://openstreetmap.org/",
                            buildLeafletHtml(
                                initialLat = initialLat,
                                initialLng = initialLng,
                                initialRadius = initialRadiusMeters.roundToInt(),
                                defaultLat = Prefs.DEFAULT_LAT,
                                defaultLng = Prefs.DEFAULT_LNG
                            ),
                            "text/html",
                            "UTF-8",
                            null
                        )
                        webViewRef = this
                    }
                }
            )

            if (loadError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AppColors.WarnBg,
                    border = BorderStroke(1.dp, AppColors.WarnText.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = "Peta online belum termuat (${loadError}). Pastikan internet aktif, atau gunakan tombol 'Posisi HP Saya' di bawah.",
                        color = AppColors.WarnText,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = AppColors.Border)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.Surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Koordinat Pusat Deteksi",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = String.format(Locale.US, "%.6f, %.6f", selectedLat, selectedLng),
                        style = TextStyle(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.TextPrimary,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (!XiaomiHelper.hasFineLocation(context)) {
                            gpsStatus = "Izin lokasi belum aktif."
                            return@OutlinedButton
                        }
                        gpsStatus = "Membaca posisi GPS saat ini..."
                        val client = LocationServices.getFusedLocationProviderClient(context)
                        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                            .addOnSuccessListener { loc ->
                                if (loc != null) {
                                    selectedLat = loc.latitude
                                    selectedLng = loc.longitude
                                    gpsStatus = "Titik dipindah ke posisi HP (${loc.accuracy.roundToInt()} m akurasi)."
                                    pushToMap(selectedLat, selectedLng, radiusMeters)
                                } else {
                                    gpsStatus = "GPS belum mendapat sinyal. Coba di ruang terbuka."
                                }
                            }
                            .addOnFailureListener {
                                gpsStatus = "Gagal membaca GPS HP."
                            }
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Posisi Saya", fontSize = 13.sp)
                }
            }

            if (gpsStatus != null) {
                Text(
                    text = gpsStatus ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Radius Lingkaran Deteksi",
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
                    onValueChange = {
                        radiusMeters = it
                        pushRadiusOnly(it)
                    },
                    valueRange = 40f..250f,
                    colors = SliderDefaults.colors(
                        thumbColor = AppColors.AccentTeal,
                        activeTrackColor = AppColors.AccentTeal
                    )
                )
                Text(
                    text = "Ketuk peta atau geser pin untuk memindah titik. Garis putus-putus biru adalah batas 50 m Balai.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = { onApply(selectedLat, selectedLng, radiusMeters) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.AccentTeal,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Terapkan Titik & Radius", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun buildLeafletHtml(
    initialLat: Double,
    initialLng: Double,
    initialRadius: Int,
    defaultLat: Double,
    defaultLng: Double
): String {
    return String.format(
        Locale.US,
        """
        <!doctype html>
        <html lang="id">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
          <style>
            html, body, #map { margin: 0; padding: 0; width: 100%%; height: 100%%; background: #e2e8f0; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <script>
            (function() {
              if (typeof L === 'undefined') {
                if (window.MapBridge) window.MapBridge.notifyError('Library peta tidak dapat dimuat');
                return;
              }
              const map = L.map('map', { zoomControl: true }).setView([%f, %f], 18);
              L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
                maxZoom: 20,
                attribution: '&copy; OpenStreetMap'
              }).addTo(map);

              // Reference ring showing the web app's 50 m office threshold.
              L.circle([%f, %f], {
                radius: 50,
                color: '#1E3A8A',
                weight: 1.5,
                dashArray: '5,5',
                fillColor: '#1E3A8A',
                fillOpacity: 0.06
              }).addTo(map).bindTooltip('Batas Web Balai (50 m)');

              const marker = L.marker([%f, %f], { draggable: true }).addTo(map);
              const circle = L.circle([%f, %f], {
                radius: %d,
                color: '#0F766E',
                weight: 2.5,
                fillColor: '#0F766E',
                fillOpacity: 0.22
              }).addTo(map);

              function syncPoint(latlng) {
                marker.setLatLng(latlng);
                circle.setLatLng(latlng);
                if (window.MapBridge) {
                  window.MapBridge.updatePoint(latlng.lat, latlng.lng);
                }
              }

              marker.on('drag', function(e) {
                circle.setLatLng(e.target.getLatLng());
              });
              marker.on('dragend', function(e) {
                syncPoint(e.target.getLatLng());
              });
              map.on('click', function(e) {
                syncPoint(e.latlng);
              });

              window.setTarget = function(lat, lng, radius) {
                const ll = L.latLng(lat, lng);
                marker.setLatLng(ll);
                circle.setLatLng(ll);
                circle.setRadius(radius);
                map.setView(ll, Math.max(map.getZoom(), 18));
              };
              window.setRadius = function(radius) {
                circle.setRadius(radius);
              };

              if (window.MapBridge) window.MapBridge.notifyReady();
            })();
          </script>
        </body>
        </html>
        """.trimIndent(),
        initialLat,
        initialLng,
        defaultLat,
        defaultLng,
        initialLat,
        initialLng,
        initialLat,
        initialLng,
        initialRadius
    )
}
