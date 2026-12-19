package id.dehos.claude10

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import android.webkit.URLUtil
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebSettingsCompat
import org.json.JSONObject
import android.os.Message
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class MainActivity : AppCompatActivity() {

    private lateinit var store: AccountStore
    private lateinit var chipRow: LinearLayout
    private lateinit var chipScroll: HorizontalScrollView
    private lateinit var webContainer: FrameLayout
    private lateinit var progress: ProgressBar
    private lateinit var bottomBar: View
    private lateinit var urlBar: View
    private lateinit var urlInput: EditText

    private var webView: WebView? = null
    private val popups = mutableListOf<WebView>()
    private var currentSlot = -1
    private var profilesSupported = false
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val fileChooser =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
            filePathCallback?.onReceiveValue(uris)
            filePathCallback = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = AccountStore(this)
        chipRow = findViewById(R.id.chipRow)
        chipScroll = findViewById(R.id.chipScroll)
        webContainer = findViewById(R.id.webContainer)
        progress = findViewById(R.id.progress)
        bottomBar = findViewById(R.id.bottomBar)
        urlBar = findViewById(R.id.urlBar)
        urlInput = findViewById(R.id.urlInput)

        val root = findViewById<View>(R.id.root)
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            // Sembunyikan bar akun saat keyboard terbuka supaya tidak menghabiskan ruang.
            bottomBar.visibility =
                if (insets.isVisible(WindowInsetsCompat.Type.ime())) View.GONE else View.VISIBLE
            WindowInsetsCompat.CONSUMED
        }

        findViewById<View>(R.id.menuBtn).setOnClickListener { showMenu(it) }
        findViewById<View>(R.id.urlReload).setOnClickListener { reloadCurrent() }
        urlInput.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null &&
                event.keyCode == KeyEvent.KEYCODE_ENTER &&
                event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_GO || enter) {
                loadAddress(urlInput.text.toString())
                true
            } else {
                false
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val topPopup = popups.lastOrNull()
                val main = webView
                when {
                    customView != null -> exitFullscreen()
                    topPopup != null -> closePopup(topPopup)
                    main != null && main.canGoBack() -> main.goBack()
                    else -> finish()
                }
            }
        })

        profilesSupported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        buildChips()

        if (!profilesSupported) {
            showUnsupportedMessage()
            return
        }

        val requested = intent?.getIntExtra(EXTRA_SLOT, -1) ?: -1
        val startSlot = if (requested in 0 until AccountStore.SLOT_COUNT) requested else store.lastSlot
        openSlot(startSlot)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val slot = intent.getIntExtra(EXTRA_SLOT, -1)
        if (profilesSupported && slot in 0 until AccountStore.SLOT_COUNT) openSlot(slot)
    }

    override fun onPause() {
        super.onPause()
        persistState()
        webView?.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
        refreshChips()
        // Sedang membuka aplikasi: limit yang baru selesai tidak perlu notifikasi.
        Claude10Widget.refreshAll(this, notify = false)
    }

    override fun onDestroy() {
        persistState()
        destroyWebViews()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- akun

    private fun profileOf(slot: Int): Profile =
        ProfileStore.getInstance().getOrCreateProfile(AccountStore.profileName(slot))

    private fun openSlot(slot: Int) {
        if (!profilesSupported) return
        if (slot == currentSlot && webView != null) return

        persistState()
        destroyWebViews()

        val wv = createWebView(slot)
        // Pastikan WebView benar-benar memakai profil akun ini. Jika tidak, berhenti
        // supaya login tidak tercampur antar akun.
        if (WebViewCompat.getProfile(wv).name != AccountStore.profileName(slot)) {
            wv.destroy()
            currentSlot = -1
            refreshChips()
            Toast.makeText(
                this,
                "Profil terpisah gagal dipasang. Jangan login dulu.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        currentSlot = slot
        store.lastSlot = slot
        webView = wv
        attach(wv)

        val isTest = slot == AccountStore.TEST_SLOT
        urlBar.visibility = if (isTest) View.VISIBLE else View.GONE
        urlInput.setText(if (isTest) store.url(slot) ?: "" else "")
        wv.loadUrl(store.url(slot) ?: if (isTest) "about:blank" else START_URL)

        refreshChips()
        scrollToChip(slot)
    }

    private fun persistState() {
        if (currentSlot < 0) return
        rememberUrl(webView, webView?.url)
        runCatching { profileOf(currentSlot).cookieManager.flush() }
    }

    private fun rememberUrl(view: WebView?, url: String?) {
        if (view == null || view !== webView || currentSlot < 0 || url == null) return
        if (currentSlot == AccountStore.TEST_SLOT) {
            // Browser tes: simpan alamat apa pun (http/https) dan tampilkan di kolom alamat.
            if (url.startsWith("http")) {
                store.setUrl(currentSlot, url)
                if (!urlInput.hasFocus()) urlInput.setText(url)
            }
            return
        }
        val host = Uri.parse(url).host ?: return
        if (host == "claude.ai" || host.endsWith(".claude.ai")) {
            store.setUrl(currentSlot, url)
        }
    }

    private fun clearSlotData(slot: Int) {
        val profile = profileOf(slot)
        profile.webStorage.deleteAllData()
        profile.geolocationPermissions.clearAll()
        webView?.clearCache(true)
        webView?.clearHistory()
        if (slot != AccountStore.TEST_SLOT) store.setUrl(slot, null)
        profile.cookieManager.removeAllCookies {
            if (slot == AccountStore.TEST_SLOT) webView?.reload() else webView?.loadUrl(START_URL)
        }
        Toast.makeText(this, "Data ${store.label(slot)} dihapus", Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------- WebView

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(slot: Int): WebView {
        // Buat profilnya dulu supaya pasti ada, baru dipasang ke WebView.
        val profile = profileOf(slot)
        val wv = WebView(this)
        // Harus dipanggil sebelum WebView dipakai untuk apa pun.
        WebViewCompat.setProfile(wv, profile.name)

        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.javaScriptCanOpenWindowsAutomatically = true
        s.setSupportMultipleWindows(true)
        s.allowFileAccess = false
        // Browser tes selalu mengambil halaman terbaru, tidak memakai cache.
        if (slot == AccountStore.TEST_SLOT) s.cacheMode = WebSettings.LOAD_NO_CACHE
        // Samakan dengan Chrome: hormati meta viewport dan jangan gelapkan halaman paksa.
        s.useWideViewPort = true
        disableForcedDarkening(s)
        s.userAgentString = browserUserAgent(s.userAgentString)

        val cookies = profile.cookieManager
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(wv, true)

        installDownloadSupport(wv, slot)
        wv.setDownloadListener { url, _, contentDisposition, mimetype, _ ->
            handleDownload(wv, slot, url, contentDisposition, mimetype)
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val uri = request.url
                return when (uri.scheme) {
                    "http", "https", "about", "blob", "data" -> false
                    else -> {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        true
                    }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                rememberUrl(view, url)
                // Simpan cookie login ke disk segera, jangan menunggu aplikasi ditutup.
                runCatching { profile.cookieManager.flush() }
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (view !== webView) return
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message
            ): Boolean {
                val popup = createWebView(currentSlot)
                popups.add(popup)
                attach(popup)
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            // Layar penuh (mis. mode presentasi) lewat Fullscreen API.
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || callback == null) return
                enterFullscreen(view, callback)
            }

            override fun onHideCustomView() {
                exitFullscreen()
            }

            override fun onCloseWindow(window: WebView?) {
                if (window != null && popups.contains(window)) closePopup(window)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                if (callback == null || params == null) return false
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    fileChooser.launch(params.createIntent())
                    true
                } catch (e: Exception) {
                    filePathCallback = null
                    false
                }
            }
        }
        return wv
    }

    /** Hapus penanda "; wv" supaya Google tidak langsung menolak login di WebView. */
    private fun browserUserAgent(default: String): String =
        default.replace("; wv", "").replace(Regex("Version/\\d+(\\.\\d+)*\\s"), "")

    private fun attach(wv: WebView) {
        // Sisipkan di bawah progress bar (progress selalu anak terakhir).
        webContainer.addView(
            wv,
            webContainer.childCount - 1,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun closePopup(popup: WebView) {
        popups.remove(popup)
        webContainer.removeView(popup)
        popup.stopLoading()
        popup.destroy()
    }

    private fun destroyWebViews() {
        exitFullscreen()
        for (popup in popups.toList()) closePopup(popup)
        webView?.let {
            webContainer.removeView(it)
            it.stopLoading()
            it.destroy()
        }
        webView = null
        progress.visibility = View.GONE
    }

    @Suppress("DEPRECATION")
    private fun disableForcedDarkening(s: WebSettings) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, false)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            WebSettingsCompat.setForceDark(s, WebSettingsCompat.FORCE_DARK_OFF)
        }
    }

    private fun enterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            callback.onCustomViewHidden()
            return
        }
        customView = view
        customViewCallback = callback
        view.setBackgroundColor(Color.BLACK)
        (window.decorView as ViewGroup).addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        WindowCompat.getInsetsController(window, view).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun exitFullscreen() {
        val view = customView ?: return
        val callback = customViewCallback
        customView = null
        customViewCallback = null
        (view.parent as? ViewGroup)?.removeView(view)
        WindowCompat.getInsetsController(window, window.decorView)
            .show(WindowInsetsCompat.Type.systemBars())
        callback?.onCustomViewHidden()
    }

    /**
     * Pasang penangkap unduhan blob:/data: (artefak, export file). Jembatan ke aplikasi hanya
     * boleh dipanggil dari situs Claude; browser Tes boleh dari semua situs.
     */
    private fun installDownloadSupport(wv: WebView, slot: Int) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        val rules = if (slot == AccountStore.TEST_SLOT) {
            setOf("*")
        } else {
            setOf("https://claude.ai", "https://*.claude.ai", "https://*.claudeusercontent.com")
        }
        runCatching {
            WebViewCompat.addWebMessageListener(
                wv, DownloadScript.BRIDGE_NAME, rules,
                WebViewCompat.WebMessageListener { _, message, _, _, _ ->
                    saveFromPage(message.data)
                }
            )
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(wv, DownloadScript.JS, rules)
            }
        }
    }

    /** Pesan dari halaman berisi nama, tipe, dan isi file (data URL base64). */
    private fun saveFromPage(raw: String?) {
        if (raw == null) return
        Thread {
            try {
                val obj = JSONObject(raw)
                val mime = obj.optString("mime").ifEmpty { "application/octet-stream" }
                val name = FileSaver.cleanName(obj.optString("name"), mime)
                val dataUrl = obj.getString("data")
                val comma = dataUrl.indexOf(',')
                require(comma >= 0) { "data tidak valid" }
                val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
                val where = FileSaver.save(this, name, mime) { it.write(bytes) }
                runOnUiThread { toastLong("Tersimpan: $where") }
            } catch (e: Exception) {
                runOnUiThread { toastLong("Gagal menyimpan file: ${e.message}") }
            }
        }.start()
    }

    /** Unduhan dari WebView: blob:/data: lewat halaman, http(s) langsung dengan cookie akun. */
    private fun handleDownload(
        wv: WebView,
        slot: Int,
        url: String,
        contentDisposition: String?,
        mimetype: String?
    ) {
        val mime = mimetype?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val name = FileSaver.cleanName(URLUtil.guessFileName(url, contentDisposition, mime), mime)
        when {
            url.startsWith("blob:") || url.startsWith("data:") -> {
                val js = DownloadScript.JS + ";window.__c10save(" +
                    JSONObject.quote(url) + "," + JSONObject.quote(name) + ");"
                wv.evaluateJavascript(js, null)
                Toast.makeText(this, "Menyiapkan $name…", Toast.LENGTH_SHORT).show()
            }
            url.startsWith("http://") || url.startsWith("https://") -> {
                val cookie = profileOf(slot).cookieManager.getCookie(url)
                val agent = wv.settings.userAgentString
                Toast.makeText(this, "Mengunduh $name…", Toast.LENGTH_SHORT).show()
                downloadHttp(url, name, mime, cookie, agent)
            }
        }
    }

    private fun downloadHttp(url: String, name: String, mime: String, cookie: String?, agent: String) {
        Thread {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15_000
                conn.readTimeout = 60_000
                conn.setRequestProperty("User-Agent", agent)
                if (!cookie.isNullOrEmpty()) conn.setRequestProperty("Cookie", cookie)
                if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
                val type = conn.contentType?.takeIf { it.isNotBlank() } ?: mime
                val where = conn.inputStream.use { input ->
                    FileSaver.save(this, name, type) { out -> input.copyTo(out) }
                }
                runOnUiThread { toastLong("Tersimpan: $where") }
            } catch (e: Exception) {
                runOnUiThread { toastLong("Gagal mengunduh: ${e.message}") }
            }
        }.start()
    }

    private fun toastLong(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun showWebViewInfo() {
        val pkg = WebViewCompat.getCurrentWebViewPackage(this)
        val profile = if (currentSlot >= 0) AccountStore.profileName(currentSlot) else "-"
        val text = "WebView: ${pkg?.packageName} ${pkg?.versionName}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Profil: $profile\n\n" +
            "User agent:\n${webView?.settings?.userAgentString}"
        AlertDialog.Builder(this)
            .setTitle("Info WebView")
            .setMessage(text)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun showUnsupportedMessage() {
        val msg = TextView(this).apply {
            text = "WebView di perangkat ini belum mendukung profil terpisah.\n\n" +
                "Perbarui \"Android System WebView\" atau Chrome lewat Play Store, " +
                "lalu buka aplikasi ini lagi."
            setTextColor(Color.parseColor("#222222"))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        webContainer.addView(msg, 0)
    }

    // ----------------------------------------------------------------- UI

    private fun buildChips() {
        chipRow.removeAllViews()
        for (slot in 0 until AccountStore.TOTAL_SLOTS) {
            val chip = TextView(this).apply {
                setTextColor(Color.WHITE)
                textSize = 13f
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener { openSlot(slot) }
                setOnLongClickListener {
                    if (slot != AccountStore.TEST_SLOT) showRenameDialog(slot)
                    true
                }
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4), dp(8), dp(4), dp(8)) }
            chipRow.addView(chip, lp)
        }
        refreshChips()
    }

    private fun refreshChips() {
        for (slot in 0 until AccountStore.TOTAL_SLOTS) {
            val chip = chipRow.getChildAt(slot) as? TextView ?: continue
            // Limit hanya ditandai dengan keterangan waktu, warna tombol tidak dibedakan.
            val limit = store.limitText(slot)
            chip.text = if (limit == null) store.label(slot) else "${store.label(slot)} ⏳$limit"
            val isTest = slot == AccountStore.TEST_SLOT
            chip.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(
                    Color.parseColor(
                        when {
                            slot == currentSlot -> if (isTest) "#4C8DF6" else "#D97757"
                            isTest -> "#2F4F7F"
                            else -> "#3A3938"
                        }
                    )
                )
            }
        }
    }

    private fun scrollToChip(slot: Int) {
        val chip = chipRow.getChildAt(slot) ?: return
        chipScroll.post { chipScroll.smoothScrollTo((chip.left - dp(24)).coerceAtLeast(0), 0) }
    }

    private fun showMenu(anchor: View) {
        val isTest = currentSlot == AccountStore.TEST_SLOT
        val isAccount = currentSlot in 0 until AccountStore.SLOT_COUNT
        val limited = isAccount && store.limitUntil(currentSlot) != null
        PopupMenu(this, anchor).apply {
            var order = 0
            menu.add(0, MENU_RELOAD, order++, if (isTest) "Muat ulang (tanpa cache)" else "Muat ulang")
            if (!isTest) menu.add(0, MENU_HOME, order++, "Beranda Claude")
            if (isAccount) {
                // Pilihan limit langsung mengarah ke akun yang sedang dibuka.
                menu.add(
                    0, MENU_LIMIT, order++,
                    if (limited) "Ubah jam limit akun ini" else "Tandai limit akun ini"
                )
                if (limited) menu.add(0, MENU_LIMIT_CLEAR, order++, "Hapus limit akun ini")
                menu.add(0, MENU_RENAME, order++, "Ganti nama akun ini")
            }
            menu.add(0, MENU_MANAGE, order++, "Kelola akun")
            if (currentSlot >= 0) {
                menu.add(
                    0, MENU_CLEAR, order++,
                    if (isTest) "Hapus data browser tes" else "Hapus data akun ini"
                )
            }
            menu.add(0, MENU_WIDGET, order++, "Tambah widget")
            menu.add(0, MENU_INFO, order++, "Info WebView")
            setOnMenuItemClickListener { item ->
                val slot = currentSlot
                when (item.itemId) {
                    MENU_RELOAD -> reloadCurrent()
                    MENU_HOME -> webView?.loadUrl(START_URL)
                    MENU_LIMIT -> if (isAccount) {
                        AccountDialogs.pickLimit(this@MainActivity, store, slot) { refreshChips() }
                    }
                    MENU_LIMIT_CLEAR -> if (isAccount) {
                        AccountDialogs.clearLimit(this@MainActivity, store, slot) { refreshChips() }
                    }
                    MENU_MANAGE -> startActivity(
                        Intent(this@MainActivity, ManagementActivity::class.java)
                    )
                    MENU_RENAME -> if (isAccount) showRenameDialog(slot)
                    MENU_CLEAR -> if (slot >= 0) confirmClear(slot)
                    MENU_WIDGET -> requestWidget()
                    MENU_INFO -> showWebViewInfo()
                }
                true
            }
            show()
        }
    }

    private fun showRenameDialog(slot: Int) {
        AccountDialogs.rename(this, store, slot) { refreshChips() }
    }

    private fun reloadCurrent() {
        val wv = webView ?: return
        if (currentSlot == AccountStore.TEST_SLOT) wv.clearCache(true)
        wv.reload()
    }

    /** Alamat tanpa skema dilengkapi: localhost/IP jadi http, selainnya https. */
    private fun loadAddress(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        val url = when {
            text.startsWith("http://") || text.startsWith("https://") -> text
            Regex("^(localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?(/.*)?$").matches(text) ->
                "http://$text"
            else -> "https://$text"
        }
        webView?.loadUrl(url)
        urlInput.clearFocus()
        WindowCompat.getInsetsController(window, urlInput).hide(WindowInsetsCompat.Type.ime())
    }

    private fun confirmClear(slot: Int) {
        AlertDialog.Builder(this)
            .setTitle("Hapus data ${store.label(slot)}?")
            .setMessage(
                "Login, cookie, dan cache akun ini akan dihapus (logout). " +
                    "Akun lain tidak terpengaruh."
            )
            .setPositiveButton("Hapus") { _, _ -> clearSlotData(slot) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun requestWidget() {
        val manager = AppWidgetManager.getInstance(this)
        if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(
                ComponentName(this, Claude10Widget::class.java), null, null
            )
        } else {
            Toast.makeText(
                this,
                "Tekan lama layar utama, pilih Widget, lalu cari Claude 10 Browser",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val ACTION_OPEN_SLOT = "id.dehos.claude10.OPEN_SLOT"
        const val EXTRA_SLOT = "slot"
        private const val START_URL = "https://claude.ai/"

        private const val MENU_RELOAD = 1
        private const val MENU_HOME = 2
        private const val MENU_RENAME = 3
        private const val MENU_CLEAR = 4
        private const val MENU_WIDGET = 5
        private const val MENU_MANAGE = 6
        private const val MENU_LIMIT = 7
        private const val MENU_LIMIT_CLEAR = 8
        private const val MENU_INFO = 9
    }
}
