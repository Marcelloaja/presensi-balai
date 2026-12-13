package id.balai.presensiauto

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

sealed interface WebAutomationOutcome {
    data class Success(val title: String, val detail: String) : WebAutomationOutcome
    data class AlreadyDone(val title: String, val detail: String) : WebAutomationOutcome
    data class DryRunReady(val selectedName: String) : WebAutomationOutcome
    data class NeedsUserAction(val title: String, val detail: String) : WebAutomationOutcome
    data class Failure(val reason: String) : WebAutomationOutcome
}

enum class RunnerMode {
    AUTO_MASUK,
    DRY_RUN
}

object AttendanceWebRunner {

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(webView: WebView) {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.setGeolocationEnabled(true)
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        // Strip the "; wv" token so the page's in-app browser detector treats this as normal Chrome.
        val ua = settings.userAgentString ?: ""
        if (ua.contains("; wv")) {
            settings.userAgentString = ua.replace("; wv", "")
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                callback.invoke(origin, true, false)
            }
        }
    }

    fun run(
        context: Context,
        targetName: String,
        mode: RunnerMode,
        allowOutOfRangeConfirm: Boolean,
        onStatusUpdate: (String) -> Unit,
        onComplete: (WebAutomationOutcome) -> Unit
    ): () -> Unit {
        val mainHandler = Handler(Looper.getMainLooper())
        var webView: WebView? = null
        var finished = false
        var timeoutRunnable: Runnable? = null

        fun finish(outcome: WebAutomationOutcome) {
            mainHandler.post {
                if (finished) return@post
                finished = true
                timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                CookieManager.getInstance().flush()
                webView?.apply {
                    stopLoading()
                    destroy()
                }
                webView = null
                onComplete(outcome)
            }
        }

        mainHandler.post {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_JAVASCRIPT) ||
                !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
            ) {
                finish(WebAutomationOutcome.Failure("WebView sistem tidak mendukung injeksi frame."))
                return@post
            }

            val wv = WebView(context.applicationContext)
            webView = wv
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            wv.layout(0, 0, 1080, 1920)
            configureWebView(wv)

            wv.webViewClient = object : WebViewClient() {
                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        val desc = error?.description?.toString() ?: "Gagal memuat halaman"
                        finish(WebAutomationOutcome.Failure("Koneksi gagal: $desc"))
                    }
                }
            }

            WebViewCompat.addWebMessageListener(
                wv,
                "PresensiBridge",
                setOf("*")
            ) { _, message, _, _, _ ->
                val raw = message.data ?: return@addWebMessageListener
                try {
                    val json = JSONObject(raw)
                    val type = json.optString("type")
                    val title = json.optString("title")
                    val detail = json.optString("status")
                    when (type) {
                        "NAME_MISSING" -> finish(
                            WebAutomationOutcome.NeedsUserAction(
                                "Nama Tidak Ditemukan",
                                "Nama '$targetName' tidak ada di daftar presensi."
                            )
                        )
                        "CLICKING" -> onStatusUpdate("Mengirim presensi untuk ${json.optString("name")}...")
                        "DRY_RUN_READY" -> finish(
                            WebAutomationOutcome.DryRunReady(json.optString("name"))
                        )
                        "SUCCESS" -> finish(WebAutomationOutcome.Success(title, detail))
                        "ALREADY_DONE" -> finish(WebAutomationOutcome.AlreadyDone(title, detail))
                        "OUT_OF_RANGE" -> finish(WebAutomationOutcome.NeedsUserAction(title, detail))
                        "LATE_REASON" -> finish(WebAutomationOutcome.NeedsUserAction(title, detail))
                        "ERROR" -> finish(WebAutomationOutcome.Failure("$title: $detail"))
                    }
                } catch (_: Exception) {
                    // Ignore malformed messages from unrelated frames.
                }
            }

            val script = buildFrameScript(
                targetName = targetName,
                mode = mode,
                allowOutOfRangeConfirm = allowOutOfRangeConfirm
            )
            WebViewCompat.addDocumentStartJavaScript(wv, script, setOf("*"))

            val timer = Runnable {
                finish(WebAutomationOutcome.Failure("Waktu tunggu halaman habis (45 detik)."))
            }
            timeoutRunnable = timer
            mainHandler.postDelayed(timer, 45_000L)

            onStatusUpdate("Membuka halaman Google Apps Script...")
            wv.loadUrl(Prefs.TARGET_URL)
        }

        return {
            finish(WebAutomationOutcome.Failure("Dibatalkan oleh pengguna."))
        }
    }

    private fun buildFrameScript(
        targetName: String,
        mode: RunnerMode,
        allowOutOfRangeConfirm: Boolean
    ): String {
        val safeName = JSONObject.quote(targetName)
        val safeMode = JSONObject.quote(mode.name)
        return """
            (function() {
              const TARGET_NAME = $safeName;
              const MODE = $safeMode;
              const ALLOW_OUT_OF_RANGE = $allowOutOfRangeConfirm;

              function post(obj) {
                try {
                  if (window.PresensiBridge) {
                    window.PresensiBridge.postMessage(JSON.stringify(obj));
                  }
                } catch (e) {}
              }

              function normalize(s) {
                return String(s || '').trim().replace(/\s+/g, ' ').toLowerCase();
              }

              function boot() {
                const sel = document.getElementById('pilih-nama');
                const btnMasuk = document.getElementById('btn-masuk');
                if (!sel || !btnMasuk) return;

                let clicked = false;
                let confirmedOutOfRange = false;
                let done = false;
                let waitCount = 0;

                const watcher = setInterval(function() {
                  if (done) { clearInterval(watcher); return; }

                  if (!clicked) {
                    waitCount++;
                    const options = Array.from(sel.options || []).filter(o => o.value && o.value.trim() !== '');
                    if (options.length === 0) {
                      if (waitCount > 70) {
                        done = true;
                        clearInterval(watcher);
                        post({ type: 'ERROR', title: 'Gagal Memuat Nama', status: 'Daftar nama belum muncul.' });
                      }
                      return;
                    }

                    const want = normalize(TARGET_NAME);
                    const match = options.find(o => normalize(o.value) === want || normalize(o.textContent) === want);
                    if (!match) {
                      done = true;
                      clearInterval(watcher);
                      post({ type: 'NAME_MISSING' });
                      return;
                    }

                    sel.value = match.value;
                    try { localStorage.setItem('presensi_nama', match.value); } catch (e) {}
                    sel.dispatchEvent(new Event('change', { bubbles: true }));

                    if (MODE === 'DRY_RUN') {
                      done = true;
                      clearInterval(watcher);
                      post({ type: 'DRY_RUN_READY', name: match.value });
                      return;
                    }

                    clicked = true;
                    post({ type: 'CLICKING', name: match.value });
                    btnMasuk.click();
                    return;
                  }

                  const titleEl = document.getElementById('main-title');
                  const statusEl = document.getElementById('status');
                  const title = titleEl ? (titleEl.innerText || '').trim() : '';
                  const statusText = statusEl ? (statusEl.innerText || '').trim() : '';

                  if (title === 'Presensi Berhasil!') {
                    done = true;
                    clearInterval(watcher);
                    post({ type: 'SUCCESS', title: title, status: statusText });
                  } else if (title === 'Sudah Absen Masuk!' || title === 'Izin Sudah Tercatat!') {
                    done = true;
                    clearInterval(watcher);
                    post({ type: 'ALREADY_DONE', title: title, status: statusText });
                  } else if (title === 'Di Luar Area Kantor') {
                    const confirmBtn = document.querySelector('#aksi-dinamis .btn-warn');
                    if (ALLOW_OUT_OF_RANGE && !confirmedOutOfRange && confirmBtn) {
                      confirmedOutOfRange = true;
                      confirmBtn.click();
                    } else if (!ALLOW_OUT_OF_RANGE) {
                      done = true;
                      clearInterval(watcher);
                      post({ type: 'OUT_OF_RANGE', title: title, status: statusText });
                    }
                  } else if (title === 'Anda Terlambat Masuk') {
                    done = true;
                    clearInterval(watcher);
                    post({ type: 'LATE_REASON', title: title, status: statusText });
                  } else if (title === 'Presensi Belum Tercatat') {
                    done = true;
                    clearInterval(watcher);
                    post({ type: 'ERROR', title: title, status: statusText });
                  }
                }, 350);
              }

              if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', boot);
              } else {
                boot();
              }
            })();
        """.trimIndent()
    }
}
