package com.chris.kitchentv

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

/**
 * Full-screen WebView around the kitchen kiosk page, built for a Google TV / Android TV remote.
 *
 *  - D-pad / OK / Back are passed to the page (the page has its own TV navigation).
 *  - Voice: this app does the listening (Android speech recognition) and hands the words to the
 *    kiosk's Jarvis. Hold OK, or press any voice/search key the remote sends, to talk. Optionally
 *    keep listening for "Hey Jarvis" (hands-free) when the kiosk's "Voice wake" setting is on.
 *  - MENU key: change the kiosk address.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private val main = Handler(Looper.getMainLooper())

    // ---- speech ----
    private var recognizer: SpeechRecognizer? = null
    private var wakeMode = false
    private var paused = true
    private var running = false
    private var oneShot = false
    private var lastBack = 0L
    private var okDownHandled = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web = WebView(this)
        setContentView(web)
        hideBars()

        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            databaseEnabled = true
            userAgentString = userAgentString + " KioskTV/1"
        }
        web.setBackgroundColor(0xFF000000.toInt())
        web.isFocusable = true
        web.addJavascriptInterface(Bridge(), "KioskTV")
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread { request.grant(request.resources) }
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun onReceivedError(view: WebView, req: WebResourceRequest, err: WebResourceError) {
                if (req.isForMainFrame) showOffline()
            }
        }
        ensureMic()
        load()
    }

    private fun hideBars() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }

    private fun prefs() = getSharedPreferences("kiosk", Context.MODE_PRIVATE)
    private fun url(): String = prefs().getString("url", null) ?: BuildConfig.DEFAULT_URL
    private fun load() { web.loadUrl(url()) }

    private fun showOffline() {
        val html = "<body style='background:#06142e;color:#fff;font-family:sans-serif;display:flex;" +
                "align-items:center;justify-content:center;height:100vh;margin:0;text-align:center'>" +
                "<div><h1>Can't reach the kitchen kiosk</h1><p style='opacity:.7'>${url()}</p>" +
                "<p style='opacity:.7'>Trying again every 15 seconds. Press MENU to change the address.</p></div></body>"
        web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        main.postDelayed({ load() }, 15000)
    }

    private fun askUrl() {
        val box = EditText(this).apply { setText(url()); setSingleLine(); setSelectAllOnFocus(true) }
        AlertDialog.Builder(this)
            .setTitle("Kiosk address")
            .setView(box)
            .setPositiveButton("Save") { _, _ -> prefs().edit().putString("url", box.text.toString().trim()).apply(); load() }
            .setNeutralButton("Reset") { _, _ -> prefs().edit().remove("url").apply(); load() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------------- keys ----------------
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode
        when (k) {
            KeyEvent.KEYCODE_BACK -> {
                if (e.action == KeyEvent.ACTION_UP) {
                    web.evaluateJavascript("(function(){return window.tvBack?window.tvBack():false})()") { r ->
                        if (r != "true") {
                            val now = System.currentTimeMillis()
                            if (now - lastBack < 2000) finish()
                            else { lastBack = now; Toast.makeText(this, "Press Back again to exit", Toast.LENGTH_SHORT).show() }
                        }
                    }
                }
                return true
            }
            KeyEvent.KEYCODE_MENU -> { if (e.action == KeyEvent.ACTION_UP) askUrl(); return true }
            KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_MEDIA_RECORD -> {
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) startOneShot()
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                // Hold OK for about a second to talk to Jarvis.
                if (e.action == KeyEvent.ACTION_DOWN) {
                    if (e.repeatCount == 0) okDownHandled = false
                    if (e.repeatCount == 8 && !okDownHandled) { okDownHandled = true; startOneShot(); return true }
                    if (okDownHandled) return true
                } else if (e.action == KeyEvent.ACTION_UP && okDownHandled) {
                    okDownHandled = false; return true
                }
            }
        }
        return super.dispatchKeyEvent(e)
    }

    // ---------------- speech ----------------
    private fun ensureMic(): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) return true
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
        return false
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == 7 && res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED && wakeMode && !paused) startListening()
    }

    private fun js(code: String) { web.evaluateJavascript(code, null) }
    private fun heard(t: String, final: Boolean) = js("window.tvHeard&&tvHeard(${JSONObject.quote(t)},$final)")
    private fun state(s: String) = js("window.tvVoiceState&&tvVoiceState('$s')")

    private fun startOneShot() {
        paused = false; oneShot = true
        cancelRecognizer()
        startListening()
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { state("none"); toast("No speech recognition service on this TV"); return }
        if (!ensureMic()) { state("blocked"); return }
        if (running) return
        running = true
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { if (oneShot) state("listening") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
            override fun onPartialResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                if (t.isNotBlank()) heard(t, false)
            }
            override fun onResults(b: Bundle?) {
                val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) heard(t, true)
                finishRound(restart = true)
            }
            override fun onError(code: Int) {
                if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { state("blocked"); finishRound(restart = false); return }
                if (oneShot && (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) state("none")
                finishRound(restart = true, delay = if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500 else 400)
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        r.startListening(i)
    }

    private fun finishRound(restart: Boolean, delay: Long = 400) {
        running = false
        recognizer?.destroy(); recognizer = null
        oneShot = false
        // Hands-free mode keeps listening; one-shot rounds just end.
        if (restart && wakeMode && !paused) main.postDelayed({ if (wakeMode && !paused && !running) startListening() }, delay)
    }

    private fun cancelRecognizer() {
        recognizer?.let { try { it.cancel(); it.destroy() } catch (_: Exception) {} }
        recognizer = null; running = false
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    inner class Bridge {
        @JavascriptInterface fun listen() { runOnUiThread { startOneShot() } }
        @JavascriptInterface fun setWake(on: Boolean) { runOnUiThread { wakeMode = on; paused = !on; if (on && !running) startListening() else if (!on) { cancelRecognizer() } } }
        @JavascriptInterface fun stop() { runOnUiThread { paused = true; cancelRecognizer() } }
        @JavascriptInterface fun version(): String = "1.0"
    }

    override fun onResume() { super.onResume(); hideBars(); web.onResume() }
    override fun onPause() { super.onPause(); cancelRecognizer(); web.onPause() }
    override fun onDestroy() { cancelRecognizer(); web.destroy(); super.onDestroy() }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) hideBars() }
}
