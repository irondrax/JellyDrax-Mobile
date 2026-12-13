package app.finpocket

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import app.finpocket.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private enum class State { SETUP, LOADING, WEB, OFFLINE }

    private lateinit var b: ActivityMainBinding
    private var webView: WebView? = null
    private var state = State.LOADING
    private var fullscreen = false
    private var webPaused = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val revealWeb = Runnable { if (state == State.LOADING && webView != null) show(State.WEB) }
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var autoOpenedDownloads = false
    private val mainBundle = Regex(""".*/main\.[^/\s]+\.bundle\.js""")

    private val filePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        fileCallback = null
    }

    private val lanPermissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Prefs.serverUrl.isBlank()) showSetup() else connect()
    }

    /** Local-network permissions this Android version actually defines. */
    private fun lanPermissions(): List<String> = listOf("android.permission.ACCESS_LOCAL_NETWORK", "android.permission.NEARBY_WIFI_DEVICES")
        .filter { runCatching { packageManager.getPermissionInfo(it, 0) }.isSuccess }
        .filter { it != "android.permission.NEARBY_WIFI_DEVICES" || Build.VERSION.SDK_INT >= 33 }

    private fun missingLanPermissions() = lanPermissions().filter {
        checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun permissionInfo(): String {
        val perms = lanPermissions()
        if (perms.isEmpty()) return "nicht nötig (Android ${Build.VERSION.RELEASE})"
        return perms.joinToString(", ") {
            val ok = checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED
            it.substringAfterLast('.') + if (ok) " ✓" else " ✗"
        } + " · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
    }

    private fun openAppSettings() = runCatching {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread { if (state == State.OFFLINE) connect(silent = true) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            if (fullscreen) v.setPadding(0, 0, 0, 0) else {
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            }
            insets
        }

        b.connectButton.setOnClickListener { submitServer() }
        b.serverInput.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_GO) { submitServer(); true } else false }
        b.setupDownloadsButton.setOnClickListener { openDownloads() }
        b.offlineDownloadsButton.setOnClickListener { openDownloads() }
        b.retryButton.setOnClickListener { connect() }
        b.changeServerButton.setOnClickListener { showSetup() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = webView
                when {
                    customView != null -> hideCustomView()
                    state == State.WEB && wv != null && wv.canGoBack() -> wv.goBack()
                    else -> finish()
                }
            }
        })

        getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(netCallback)

        val missing = missingLanPermissions()
        if (missing.isNotEmpty()) { Prefs.lanAsked = true; lanPermissionRequest.launch(missing.toTypedArray()) }
        else if (Prefs.serverUrl.isBlank()) showSetup() else connect()
        handleIntent(intent)
        checkForUpdateInBackground()
    }

    /** Daily background check; offers the update once per new version. */
    private fun checkForUpdateInBackground() {
        if (!Updater.dueForAutoCheck()) return
        lifecycleScope.launch {
            val rel = withContext(Dispatchers.IO) { runCatching { Updater.fetchLatest() }.getOrNull() } ?: return@launch
            if (!Updater.isNewer(rel.version) || Updater.skippedVersion == rel.version || isFinishing) return@launch
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle("Update verfügbar")
                .setMessage("JellyDrax Mobile ${rel.version} ist da (installiert: ${BuildConfig.VERSION_NAME}).\n\n" +
                    rel.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", "").take(600))
                .setPositiveButton("Jetzt aktualisieren") { _, _ ->
                    startActivity(Intent(this@MainActivity, SettingsActivity::class.java)
                        .putExtra(SettingsActivity.EXTRA_SECTION, SettingsActivity.S_UPDATES)
                        .putExtra(SettingsActivity.EXTRA_INSTALL, true))
                }
                .setNeutralButton("Überspringen") { _, _ -> Updater.skippedVersion = rel.version }
                .setNegativeButton("Später", null)
                .show()
        }
    }

    override fun onPause() {
        super.onPause()
        pauseWebIfIdle()
    }

    /**
     * Saves battery: when the app goes to the background and nothing is playing,
     * stop the web client's timers and rendering. Music or video keeps running.
     */
    private fun pauseWebIfIdle() {
        val wv = webView ?: return
        if (state != State.WEB || isChangingConfigurations) return
        wv.evaluateJavascript(
            "Array.from(document.querySelectorAll('video,audio')).some(function(m){return !m.paused && !m.ended})"
        ) { playing ->
            if (playing != "true" && !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && webView === wv && !webPaused) {
                wv.onPause()
                wv.pauseTimers()
                webPaused = true
            }
        }
    }

    private fun resumeWeb() {
        val wv = webView ?: return
        if (!webPaused) return
        wv.resumeTimers()
        wv.onResume()
        webPaused = false
    }

    override fun onResume() {
        super.onResume()
        resumeWeb()
        Ui.apply(this, b.root)
        webView?.settings?.textZoom = Opt.textSize.value.toInt()
        webView?.evaluateJavascript("window.JD && window.JD.reload()", null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        when (i?.getStringExtra(EXTRA_ACTION)) {
            ACTION_CHANGE_SERVER -> showSetup()
            ACTION_RECONNECT -> connect()
        }
    }

    override fun onDestroy() {
        runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(netCallback) }
        webView?.destroy()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- states

    private fun show(s: State) {
        state = s
        b.setupView.visibility = if (s == State.SETUP) View.VISIBLE else View.GONE
        b.offlineView.visibility = if (s == State.OFFLINE) View.VISIBLE else View.GONE
        b.loadingView.visibility = if (s == State.LOADING) View.VISIBLE else View.GONE
        b.webContainer.visibility = if (s == State.WEB || s == State.LOADING) View.VISIBLE else View.GONE
    }

    private fun hasDownloads() = DownloadStore.all().any { it.status == Status.DONE }

    private fun showSetup() {
        b.serverInput.setText(Prefs.serverUrl)
        b.setupError.visibility = View.GONE
        b.forceButton.visibility = View.GONE
        b.permButton.visibility = View.GONE
        b.setupDownloadsButton.visibility = if (DownloadStore.all().isNotEmpty()) View.VISIBLE else View.GONE
        show(State.SETUP)
    }

    private fun showOffline(reason: String) {
        b.offlineText.text = "$reason\n${Prefs.serverUrl}\n\nDeine heruntergeladenen Medien kannst du trotzdem ansehen."
        b.offlineDownloadsButton.isEnabled = DownloadStore.all().isNotEmpty()
        show(State.OFFLINE)
        if (!autoOpenedDownloads && hasDownloads()) {
            autoOpenedDownloads = true
            openDownloads()
        }
    }

    private fun openDownloads() = startActivity(Intent(this, DownloadsActivity::class.java))

    private fun submitServer() {
        val raw = b.serverInput.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return
        b.connectButton.isEnabled = false
        b.setupError.visibility = View.GONE
        lifecycleScope.launch {
            val cands = candidates(raw)
            b.setupError.text = "Suche Server …"
            b.setupError.setTextColor(getColor(R.color.text_dim))
            b.setupError.visibility = View.VISIBLE
            val report = mutableListOf<String>()
            val found = withContext(Dispatchers.IO) {
                cands.firstOrNull { url ->
                    val (name, err) = Net.probe(url)
                    if (name == null) report += "• $url\n   → $err"
                    name != null
                }
            }
            b.connectButton.isEnabled = true
            if (found == null) {
                b.setupError.setTextColor(getColor(R.color.danger))
                b.setupError.text = "Kein Jellyfin-Server gefunden.\n\n" + report.joinToString("\n") +
                    "\n\nNetzwerk des Handys: ${networkInfo()}" +
                    "\nHeimnetz-Berechtigung: ${permissionInfo()}" +
                    "\n\nTipp: Öffne ${cands.firstOrNull { it.startsWith("http://") } ?: cands.first()} im Samsung-Internet-Browser. Klappt es dort auch nicht, liegt es am Netzwerk oder Server."
                b.forceButton.visibility = View.VISIBLE
                if (missingLanPermissions().isNotEmpty()) {
                    b.permButton.visibility = View.VISIBLE
                    b.permButton.setOnClickListener {
                        val m = missingLanPermissions()
                        if (m.any { shouldShowRequestPermissionRationale(it) } || !Prefs.lanAsked) {
                            Prefs.lanAsked = true
                            lanPermissionRequest.launch(m.toTypedArray())
                        } else openAppSettings()
                    }
                }
                b.forceButton.setOnClickListener {
                    val url = cands.firstOrNull { it.startsWith("http://") && Uri.parse(it).port != -1 }
                        ?: cands.firstOrNull { it.startsWith("http://") } ?: cands.first()
                    webView?.destroy(); webView = null; b.webContainer.removeAllViews()
                    Prefs.serverUrl = url
                    Prefs.skipCheck = true
                    loadWeb(url)
                }
            } else {
                b.setupError.visibility = View.GONE
                if (found != Prefs.serverUrl) { webView?.destroy(); webView = null; b.webContainer.removeAllViews() }
                Prefs.serverUrl = found
                Prefs.skipCheck = false
                connect()
            }
        }
    }

    private fun candidates(input: String): List<String> {
        var s = input.trim().trimEnd('/')
        s = s.replace(Regex("(?i)/web(/.*)?$"), "")
        val out = mutableListOf<String>()
        if (s.startsWith("http://", true) || s.startsWith("https://", true)) {
            out += s
            val u = Uri.parse(s)
            if (u.port == -1 && s.startsWith("http://", true)) out += "http://${u.host}:8096${u.path.orEmpty()}"
        } else {
            out += "https://$s"; out += "http://$s"
            if (!s.substringBefore('/').contains(':')) {
                val host = s.substringBefore('/'); val rest = s.removePrefix(host)
                out += "http://$host:8096$rest"; out += "https://$host:8920$rest"
            }
        }
        return out.distinct()
    }

    private fun networkInfo(): String {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return "unbekannt"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "keine Verbindung"
        val parts = mutableListOf<String>()
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) parts += "WLAN"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) parts += "Mobile Daten"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) parts += "Ethernet"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) parts += "VPN aktiv"
        return parts.joinToString(" + ").ifEmpty { "unbekannt" }
    }

    private fun connect(silent: Boolean = false) {
        val server = Prefs.serverUrl
        if (server.isBlank()) { showSetup(); return }
        if (Prefs.skipCheck && !silent) { loadWeb(server); return }
        if (!silent) { b.loadingText.text = "Verbinde mit $server …"; show(State.LOADING) }
        // Create the WebView while the server check runs; that is the slowest part of a cold start.
        if (webView == null) createWebView(server)
        lifecycleScope.launch {
            val (name, err) = withContext(Dispatchers.IO) { Net.probe(server) }
            if (name != null) {
                App.instance.appScope.launch { SyncManager.syncPending() }
                loadWeb(server)
            } else if (!silent) {
                showOffline("Dein Jellyfin-Server ist gerade nicht erreichbar.\n($err · ${networkInfo()})")
            }
        }
    }

    // ---------------------------------------------------------------- web

    private fun loadWeb(server: String) {
        val wv = webView ?: createWebView(server)
        resumeWeb()
        if (wv.url.isNullOrEmpty() || wv.url == "about:blank") {
            show(State.LOADING)
            b.loadingText.text = "Lade Bibliothek …"
            wv.loadUrl("$server/web/")
        } else {
            show(State.LOADING)
            b.loadingText.text = "Lade Bibliothek …"
            wv.reload()
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun createWebView(server: String): WebView {
        val wv = WebView(this)
        webView = wv
        b.webContainer.addView(wv, 0)
        wv.setBackgroundColor(Ui.look.bg)
        // No scroll bars on the right edge; scrolling stays the same.
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        // No stretch/bounce at the top and bottom edge.
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        with(wv.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            userAgentString = "$userAgentString JellyDraxMobile/${BuildConfig.VERSION_NAME}"
            textZoom = Opt.textSize.value.toInt()
        }
        CookieManager.getInstance().setAcceptCookie(true)
        wv.addJavascriptInterface(Bridge(), "JellyDrax")
        wv.webViewClient = Client(server)
        wv.webChromeClient = Chrome()
        wv.setDownloadListener { url, _, _, _, _ ->
            // Fallback when the web client uses a plain browser download.
            val s = Prefs.session
            if (s != null) startDownloads(listOf(DownloadRequest(null, url, null)), s)
        }
        return wv
    }

    private inner class Client(private val server: String) : WebViewClient() {
        private val serverHost = Uri.parse(server).host

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url
            val path = url.path?.lowercase(Locale.ROOT) ?: return null
            return when {
                path.matches(mainBundle) && url.getQueryParameter("deferred") == null -> asset("native/injectionScript.js")
                path.contains("/native/") -> asset("native/${url.lastPathSegment}")
                Prefs.ignoreServerCss && (path.endsWith("/branding/css") || path.endsWith("/branding/css.css")) ->
                    WebResourceResponse("text/css", "utf-8", ByteArrayInputStream(ByteArray(0)))
                Prefs.ignoreServerCss && path.endsWith("/branding/configuration") -> brandingWithoutCss(url.toString())
                else -> null
            }
        }

        /** Server branding minus its custom CSS, so JellyDrax' own design is not overridden. */
        private fun brandingWithoutCss(u: String): WebResourceResponse? = try {
            Net.client.newCall(okhttp3.Request.Builder().url(u).build()).execute().use { r ->
                if (!r.isSuccessful) return null
                val o = JSONObject(r.body!!.string())
                listOf("CustomCss", "customCss").forEach { if (o.has(it)) o.put(it, "") }
                WebResourceResponse(
                    "application/json", "utf-8", 200, "OK",
                    mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store"),
                    ByteArrayInputStream(o.toString().toByteArray())
                )
            }
        } catch (e: Exception) {
            null
        }

        private fun asset(name: String): WebResourceResponse = try {
            val mime = when (name.substringAfterLast('.')) {
                "css" -> "text/css"
                "woff2" -> "font/woff2"
                "svg" -> "image/svg+xml"
                "json" -> "application/json"
                else -> "application/javascript"
            }
            WebResourceResponse(mime, if (mime.startsWith("font")) null else "utf-8", 200, "OK",
                mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-cache"), assets.open(name))
        } catch (e: Exception) {
            WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url
            if (u.host == serverHost || u.scheme == "about" || u.scheme == "blob" || u.scheme == "data") return false
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, u)) }
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {}

        override fun onPageFinished(view: WebView, url: String?) {
            // The web client reports itself ready (Bridge.onReady) once the JellyDrax design is in place.
            // Until then the app's own loading screen stays; this is only the fallback.
            if (state == State.LOADING) {
                handler.removeCallbacks(revealWeb)
                handler.postDelayed(revealWeb, 8000)
            }
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                view.loadUrl("about:blank")
                showOffline("Weboberfläche konnte nicht geladen werden:\n${error.description} (Code ${error.errorCode})")
            }
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame && response.statusCode >= 500) {
                showOffline("Der Server antwortet mit Fehler ${response.statusCode}.")
            }
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (customView != null) { callback.onCustomViewHidden(); return }
            customView = view
            customViewCallback = callback
            b.fullscreenContainer.addView(view)
            b.fullscreenContainer.visibility = View.VISIBLE
            setFullscreen(true)
        }

        override fun onHideCustomView() = hideCustomView()

        override fun onShowFileChooser(webView: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = cb
            return try { filePicker.launch(params.createIntent()); true } catch (e: Exception) { fileCallback = null; false }
        }
    }

    private fun hideCustomView() {
        val v = customView ?: return
        b.fullscreenContainer.removeView(v)
        b.fullscreenContainer.visibility = View.GONE
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        setFullscreen(false)
    }

    private fun setFullscreen(on: Boolean) {
        if (fullscreen == on) return
        fullscreen = on
        val c = WindowInsetsControllerCompat(window, window.decorView)
        if (on) {
            c.hide(WindowInsetsCompat.Type.systemBars())
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        ViewCompat.requestApplyInsets(b.root)
    }

    private fun startDownloads(reqs: List<DownloadRequest>, s: Session) {
        if (reqs.isEmpty()) return
        val label = if (reqs.size == 1) "„${reqs[0].title ?: "Element"}“" else "${reqs.size} Elemente"
        Toast.makeText(this, "Download wird vorbereitet: $label", Toast.LENGTH_SHORT).show()
        App.instance.appScope.launch {
            val r = Downloader.enqueue(applicationContext, reqs, s)
            withContext(Dispatchers.Main) {
                val msg = buildString {
                    if (r.queued > 0) append("${r.queued} Download(s) gestartet. ")
                    if (r.skipped > 0) append("${r.skipped} bereits vorhanden. ")
                    if (r.errors.isNotEmpty()) append("Fehler: ").append(r.errors.take(2).joinToString("; "))
                }.trim()
                if (msg.isNotEmpty()) Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun parseSession(json: String?): Session? = try {
        val o = JSONObject(json ?: "{}")
        Session(o.optString("serverUrl").trimEnd('/'), o.optString("token"), o.optString("userId"), Prefs.deviceId)
            .takeIf { it.isValid }
    } catch (e: Exception) { null }

    /** Methods called by nativeshell.js inside the Jellyfin web client. */
    inner class Bridge {
        @JavascriptInterface
        fun getDeviceInformation(): String {
            val name = Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
            return JSONObject()
                .put("deviceId", Prefs.deviceId)
                .put("deviceName", name)
                .put("appName", "JellyDrax Mobile")
                .put("appVersion", BuildConfig.VERSION_NAME)
                .toString()
        }

        @JavascriptInterface
        fun getConfig(): String = LookPrefs.webConfig()

        @JavascriptInterface
        fun onReady() = runOnUiThread {
            handler.removeCallbacks(revealWeb)
            if (state == State.LOADING) show(State.WEB)
        }

        @JavascriptInterface
        fun onSession(json: String?) {
            val s = parseSession(json) ?: return
            Prefs.session = s
            App.instance.appScope.launch { SyncManager.syncPending() }
        }

        @JavascriptInterface
        fun downloadFiles(itemsJson: String?, sessionJson: String?) {
            val s = parseSession(sessionJson) ?: Prefs.session
            val reqs = runCatching {
                val a = JSONArray(itemsJson ?: "[]")
                (0 until a.length()).map { i ->
                    val o = a.getJSONObject(i)
                    DownloadRequest(
                        o.optString("itemId").ifEmpty { null }, o.optString("url").ifEmpty { null },
                        o.optString("title").ifEmpty { null }
                    )
                }
            }.getOrDefault(emptyList())
            runOnUiThread {
                if (s == null) Toast.makeText(this@MainActivity, "Nicht angemeldet – bitte neu einloggen.", Toast.LENGTH_LONG).show()
                else { Prefs.session = s; startDownloads(reqs, s) }
            }
        }

        @JavascriptInterface
        fun openDownloadManager(sessionJson: String?) {
            parseSession(sessionJson)?.let { Prefs.session = it }
            runOnUiThread { openDownloads() }
        }

        @JavascriptInterface
        fun openClientSettings() = runOnUiThread { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }

        @JavascriptInterface
        fun openServerSelection() = runOnUiThread { showSetup() }

        @JavascriptInterface
        fun enableFullscreen() = runOnUiThread { setFullscreen(true) }

        @JavascriptInterface
        fun disableFullscreen() = runOnUiThread { if (customView == null) setFullscreen(false) }

        @JavascriptInterface
        fun openUrl(url: String?) = runOnUiThread {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        }

        @JavascriptInterface
        fun exitApp() = runOnUiThread { finish() }
    }

    companion object {
        const val EXTRA_ACTION = "action"
        const val ACTION_CHANGE_SERVER = "change_server"
        const val ACTION_RECONNECT = "reconnect"
    }
}
