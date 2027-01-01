package com.johancarrion.core

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.os.Message
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewCompat
import java.io.ByteArrayInputStream

/**
 * Navegador interno: un WebView con identidad de Chrome, ventanas emergentes dentro de la app
 * (inicio de sesión con Google/Xiaomi/etc.), cookies persistentes, descargas, cámara/micrófono,
 * selector de archivos y video a pantalla completa. Lo usan el navegador y las apps instaladas.
 */
class WebHost(
    private val activity: Activity,
    private val container: FrameLayout,
    private val listener: Listener,
    private val contentBlocker: ContentBlocker? = null,
    private val profileName: String? = null,
    private val retainWebViewIdentity: Boolean = false
) {
    interface Listener {
        fun onUrl(url: String) {}
        fun onTitle(title: String?) {}
        fun onProgress(percent: Int) {}
        fun onBlockedRequest() {}
        /** La página principal terminó de cargar. */
        fun onPageFinished(url: String) {}
    }

    val web: WebView = WebView(activity)
    private val mimoResponseLayout = MimoResponseLayout(web)

    /** Banderas de las barras del sistema a restaurar al salir de pantalla completa. */
    var normalSystemUiFlags: Int = 0

    @Volatile var blockingEnabled: Boolean = true

    private var darkPages = false
    private var blockPopups = true
    private var thirdPartyCookies = true
    private data class Popup(val frame: LinearLayout, val web: WebView)
    private val popups = ArrayList<Popup>()
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var pendingPermission: PermissionRequest? = null
    private var permissionDialog: AlertDialog? = null

    init {
        profileName?.let { WebViewCompat.setProfile(web, it) }
        configure(web)
        web.webViewClient = Client(popup = false)
        web.webChromeClient = MainChrome()
        container.addView(web, MATCH, MATCH)
        if (contentBlocker != null) {
            ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? =
                    blockedResponse(request)
            })
        }
    }

    // ---------- API pública ----------

    fun load(url: String) = web.loadUrl(url)
    fun reload() = web.reload()

    fun setPageOptions(darkPages: Boolean, blockPopups: Boolean, thirdPartyCookies: Boolean) {
        this.darkPages = darkPages
        this.blockPopups = blockPopups
        this.thirdPartyCookies = thirdPartyCookies
        applyPageOptions(web)
        popups.forEach { applyPageOptions(it.web) }
    }

    private fun applyPageOptions(view: WebView) {
        view.settings.javaScriptCanOpenWindowsAutomatically = !blockPopups
        cookies(view).setAcceptThirdPartyCookies(view, thirdPartyCookies)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(view.settings, darkPages)
        }
    }

    private val mobileUserAgent by lazy { web.settings.userAgentString }
    private var desktopSite = false

    fun setDesktopSite(enabled: Boolean) {
        desktopSite = enabled
        applyDesktopSite(web)
        popups.forEach { applyDesktopSite(it.web) }
    }

    private fun applyDesktopSite(view: WebView) {
        val agent = if (desktopSite) {
            val platform = if (retainWebViewIdentity) "(X11; Linux x86_64; wv)" else "(X11; Linux x86_64)"
            mobileUserAgent.replace(Regex("\\(Linux; Android [^)]*\\)"), platform)
                .replace(" Mobile Safari/", " Safari/")
        } else mobileUserAgent
        if (view.settings.userAgentString != agent) view.settings.userAgentString = agent
        view.settings.loadWithOverviewMode = desktopSite
        setUserAgentMetadata(view, agent, mobile = !desktopSite)
    }

    private fun cookies(view: WebView = web) =
        if (profileName == null) CookieManager.getInstance() else WebViewCompat.getProfile(view).cookieManager

    fun deleteOrigin(origin: String) {
        val storage = if (profileName == null) WebStorage.getInstance() else WebViewCompat.getProfile(web).webStorage
        storage.deleteOrigin(origin)
    }

    /** true si consumió el "atrás" (pantalla completa, popup o historial). */
    fun goBack(): Boolean {
        if (customView != null) {
            exitFullscreen()
            return true
        }
        popups.lastOrNull()?.let {
            val p = it.web
            if (p.canGoBack()) p.goBack() else closePopup(p)
            return true
        }
        if (web.canGoBack()) {
            web.goBack()
            return true
        }
        return false
    }

    fun onPause() {
        cookies().flush()
        web.onPause()
    }

    fun onResume() = web.onResume()

    fun destroy() {
        permissionDialog?.dismiss()
        permissionDialog = null
        pendingPermission?.deny()
        pendingPermission = null
        exitFullscreen()
        if (contentBlocker != null) ServiceWorkerController.getInstance().setServiceWorkerClient(null)
        popups.toList().forEach { closePopup(it.web) }
        container.removeView(web)
        web.destroy()
    }

    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != REQ_FILE) return false
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
        fileCallback = null
        return true
    }

    fun onRequestPermissionsResult(requestCode: Int): Boolean {
        if (requestCode != REQ_PERMISSION) return false
        val req = pendingPermission ?: return true
        pendingPermission = null
        val ok = allowedResources(req).filter { hasPermission(it) }
        if (ok.isEmpty()) req.deny() else req.grant(ok.toTypedArray())
        return true
    }

    // ---------- configuración del WebView ----------

    private fun setUserAgentMetadata(view: WebView, ua: String, mobile: Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        val major = Regex("Chrome/(\\d+)").find(ua)?.groupValues?.get(1) ?: "126"
        fun brand(name: String, version: String) = UserAgentMetadata.BrandVersion.Builder()
            .setBrand(name).setMajorVersion(version).setFullVersion("$version.0.0.0").build()
        val product = if (retainWebViewIdentity) "Android WebView" else "Google Chrome"
        val hints = UserAgentMetadata.Builder()
            .setBrandVersionList(listOf(brand("Chromium", major), brand(product, major), brand("Not.A/Brand", "24")))
            .setMobile(mobile)
            .setPlatform(if (mobile) "Android" else "Linux")
            .build()
        WebSettingsCompat.setUserAgentMetadata(view.settings, hints)
    }

    private fun configure(w: WebView) {
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setSupportMultipleWindows(true)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false

        // Identidad de navegador: sin "wv" ni "Version/4.0", marcas de Chrome y sin X-Requested-With,
        // para que Google, Xiaomi, etc. no traten la app como un WebView incrustado.
        if (retainWebViewIdentity) {
            s.useWideViewPort = true
        } else {
            val ua = s.userAgentString.replace("; wv", "").replace(" Version/4.0", "")
            s.userAgentString = ua
            setUserAgentMetadata(w, ua, mobile = true)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                WebSettingsCompat.setRequestedWithHeaderOriginAllowList(s, emptySet())
            }
        }

        cookies(w).setAcceptCookie(true)
        applyPageOptions(w)
        w.setDownloadListener { url, userAgent, contentDisposition, mime, _ -> download(url, userAgent, contentDisposition, mime) }
    }

    // ---------- navegación ----------

    private fun blockedResponse(request: WebResourceRequest): WebResourceResponse? {
        if (!blockingEnabled || request.isForMainFrame || request.url.scheme !in setOf("https", "http")) return null
        val host = request.url.host ?: return null
        if (contentBlocker?.blocks(host) != true) return null
        listener.onBlockedRequest()
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    private inner class Client(private val popup: Boolean, private val originLabel: TextView? = null) : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            blockedResponse(request)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url
            return when (u.scheme) {
                "http", "https" -> false // todo se queda dentro de la app, como en un navegador
                "intent" -> {
                    try {
                        val i = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                            component = null
                            selector = null
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        activity.startActivity(i)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> {
                    openExternal(u) // tel:, mailto:, market:, etc.
                    true
                }
            }
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            if (url == null) return
            if (!popup) listener.onUrl(url)
            else showPopupOrigin(url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            cookies().flush()
            if (popup && url != null) showPopupOrigin(url)
            if (!popup) {
                mimoResponseLayout.apply(url)
                if (url != null) {
                    listener.onUrl(url)
                    listener.onPageFinished(url)
                }
                listener.onTitle(view.title)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            if (!popup && url != null) {
                mimoResponseLayout.apply(url)
                listener.onUrl(url)
            }
        }

        private fun showPopupOrigin(url: String) {
            val uri = Uri.parse(url)
            originLabel?.text = uri.host?.let { host ->
                val port = if (uri.port == -1) "" else ":${uri.port}"
                "${uri.scheme}://$host$port"
            } ?: "Ventana del sitio"
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!popup && request.isForMainFrame) {
                val target = request.url.toString().replace("'", "%27")
                val html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>" +
                    "<body style='font-family:sans-serif;text-align:center;padding:48px 24px;background:#fff;color:#222'>" +
                    "<h2>Sin conexi&oacute;n</h2><p>No se pudo cargar la p&aacute;gina.</p>" +
                    "<button style='font-size:18px;padding:12px 28px' onclick=\"location.href='$target'\">Reintentar</button>" +
                    "</body></html>"
                view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
        }
    }

    private inner class MainChrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = listener.onProgress(newProgress)

        override fun onReceivedTitle(view: WebView, title: String?) = listener.onTitle(title)

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (blockPopups && !isUserGesture) return false
            val popup = WebView(activity)
            profileName?.let { WebViewCompat.setProfile(popup, it) }
            configure(popup)
            if (desktopSite) applyDesktopSite(popup)
            val origin = TextView(activity).apply {
                text = "Ventana del sitio"
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(8), 0)
            }
            popup.webViewClient = Client(popup = true, originLabel = origin)
            popup.webChromeClient = object : WebChromeClient() {
                override fun onCloseWindow(window: WebView) = closePopup(window)
            }

            val frame = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.WHITE)
                addView(LinearLayout(activity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(0xFF202440.toInt())
                    addView(origin, LinearLayout.LayoutParams(0, MATCH, 1f))
                    addView(TextView(activity).apply {
                        text = "✕"
                        textSize = 18f
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER
                        contentDescription = "Cerrar ventana del sitio"
                        isFocusable = true
                        setOnClickListener { closePopup(popup) }
                    }, LinearLayout.LayoutParams(dp(48), MATCH))
                }, LinearLayout.LayoutParams(MATCH, dp(48)))
                addView(popup, LinearLayout.LayoutParams(MATCH, 0, 1f))
            }
            container.addView(frame, MATCH, MATCH)
            popups.add(Popup(frame, popup))

            val transport = resultMsg.obj as WebView.WebViewTransport
            transport.webView = popup
            resultMsg.sendToTarget()
            return true
        }

        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = callback
            return try {
                @Suppress("DEPRECATION")
                activity.startActivityForResult(params.createIntent(), REQ_FILE)
                true
            } catch (e: ActivityNotFoundException) {
                fileCallback = null
                false
            }
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val resources = allowedResources(request)
            val origin = request.origin
            if (resources.isEmpty() || origin.scheme != "https" || origin.host.isNullOrBlank() ||
                pendingPermission != null || activity.isFinishing
            ) {
                request.deny()
                return
            }
            val port = if (origin.port == -1) "" else ":${origin.port}"
            val names = resources.map {
                if (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE) "la cámara" else "el micrófono"
            }.joinToString(" y ")
            pendingPermission = request
            permissionDialog = AlertDialog.Builder(activity)
                .setTitle("Permiso del sitio")
                .setMessage("¿Permitir que https://${origin.host}$port use $names?")
                .setPositiveButton("Permitir esta vez") { _, _ ->
                    if (pendingPermission === request) grantSitePermission(request, resources)
                }
                .setNegativeButton("Bloquear") { _, _ -> denySitePermission(request) }
                .setOnCancelListener { denySitePermission(request) }
                .create()
            permissionDialog?.setOnDismissListener { permissionDialog = null }
            permissionDialog?.show()
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) {
            if (pendingPermission !== request) return
            pendingPermission = null
            permissionDialog?.dismiss()
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (customView != null) {
                callback.onCustomViewHidden()
                return
            }
            customView = view
            customCallback = callback
            web.visibility = View.GONE
            container.addView(view, MATCH, MATCH)
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }

        override fun onHideCustomView() = exitFullscreen()
    }

    private fun exitFullscreen() {
        val v = customView ?: return
        container.removeView(v)
        customView = null
        customCallback?.onCustomViewHidden()
        customCallback = null
        web.visibility = View.VISIBLE
        @Suppress("DEPRECATION")
        activity.window.decorView.systemUiVisibility = normalSystemUiFlags
    }

    // ---------- popups ----------

    private fun closePopup(w: WebView) {
        val popup = popups.firstOrNull { it.web === w } ?: return
        popups.remove(popup)
        container.removeView(popup.frame)
        popup.frame.removeAllViews()
        w.stopLoading()
        w.destroy()
        cookies().flush()
    }

    // ---------- permisos de cámara / micrófono ----------

    private fun denySitePermission(request: PermissionRequest) {
        if (pendingPermission !== request) return
        pendingPermission = null
        request.deny()
    }

    private fun grantSitePermission(request: PermissionRequest, resources: List<String>) {
        val missing = resources.filterNot(::hasPermission).flatMap(::androidPermissions).distinct()
        if (missing.isEmpty()) {
            pendingPermission = null
            request.grant(resources.toTypedArray())
        } else {
            activity.requestPermissions(missing.toTypedArray(), REQ_PERMISSION)
        }
    }

    private fun allowedResources(r: PermissionRequest): List<String> =
        r.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }

    private fun androidPermissions(resource: String): List<String> = when (resource) {
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> listOf(Manifest.permission.RECORD_AUDIO)
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> listOf(Manifest.permission.CAMERA)
        else -> emptyList()
    }

    private fun hasPermission(resource: String) =
        androidPermissions(resource).all { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    // ---------- descargas y enlaces externos ----------

    private fun download(url: String, userAgent: String?, contentDisposition: String?, mime: String?) {
        if (!url.startsWith("http")) {
            Toast.makeText(activity, "Este tipo de descarga no es compatible", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val name = URLUtil.guessFileName(url, contentDisposition, mime)
            val req = DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            if (userAgent != null) req.addRequestHeader("User-Agent", userAgent)
            cookies().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
            (activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            Toast.makeText(activity, "Descargando $name", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            openExternal(Uri.parse(url))
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val REQ_FILE = 7001
        const val REQ_PERMISSION = 7002
    }
}
