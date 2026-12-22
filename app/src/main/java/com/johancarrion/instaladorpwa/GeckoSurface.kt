package com.johancarrion.instaladorpwa

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.johancarrion.core.WebHost
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebResponse

internal class GeckoSurface(
    private val activity: Activity,
    private val container: FrameLayout,
    private val listener: WebHost.Listener,
    private val privateMode: Boolean
) : BrowserSurface {
    private val runtime = GeckoBrowser.runtime(activity)
    private val handler = Handler(Looper.getMainLooper())
    private val documents = mutableListOf<Document>()
    private val primary = createDocument()
    private val active get() = documents.lastOrNull() ?: primary
    private var running = true
    private var pageToolsReady = false
    private var pendingNavigate: (() -> Unit)? = null
    private var blockPopups = true
    private var fullScreen = false
    private var destroyed = false
    private var mediaPermission: Pair<List<String>, GeckoSession.PermissionDelegate.Callback>? = null
    private var pendingFile: ((List<Uri>) -> Unit)? = null
    private var pendingDownload: Download? = null
    private var promptDialog: AlertDialog? = null
    private var nextRequest = 0
    private var toolsExtension: WebExtension? = null
    private val originalSystemUi = activity.window.decorView.systemUiVisibility

    override val view: View get() = active.view
    override val url get() = primary.url
    override val title get() = primary.title
    override val canGoBack get() = fullScreen || documents.size > 1 || active.canGoBack
    override val canGoForward get() = active.canGoForward
    override var blockingEnabled = true
        set(value) {
            field = value
            documents.forEach { it.session.settings.useTrackingProtection = value }
        }

    init {
        attach(primary)
        primary.session.open(runtime)
        GeckoBrowser.pageTools(activity).accept(
            { extension ->
                if (!destroyed && extension != null) {
                    documents.forEach { connectTools(it, extension) }
                    toolsExtension = extension
                }
                finishLoadingTools()
            },
            { finishLoadingTools() }
        )
    }

    private class Document(val view: GeckoView, val session: GeckoSession) {
        var url: String? = null
        var title: String? = null
        var canGoBack = false
        var canGoForward = false
        var state: GeckoSession.SessionState? = null
        var port: WebExtension.Port? = null
        var zoom = 100
        var reader: Pair<Int, (String?) -> Unit>? = null
        var popupRoot: LinearLayout? = null
        var origin: TextView? = null
    }

    private fun createDocument(): Document {
        val settings = GeckoSessionSettings.Builder().usePrivateMode(privateMode).useTrackingProtection(true).build()
        return Document(GeckoView(activity), GeckoSession(settings))
    }

    private fun attach(document: Document) {
        val underlying = documents.lastOrNull()
        underlying?.let {
            (it.popupRoot ?: it.view).visibility = View.INVISIBLE
            it.session.setActive(false)
        }
        if (underlying != null) {
            val popup = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(BrowserChrome.surface)
            }
            val origin = TextView(activity).apply {
                text = "Ventana del sitio"
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, 0, 0)
                setTextColor(BrowserChrome.text)
                maxLines = 1
            }
            document.origin = origin
            popup.addView(LinearLayout(activity).apply {
                addView(origin, LinearLayout.LayoutParams(0, -1, 1f))
                addView(TextView(activity).apply {
                    text = "×"
                    textSize = 25f
                    gravity = Gravity.CENTER
                    contentDescription = "Cerrar ventana del sitio"
                    setTextColor(BrowserChrome.accent)
                    isFocusable = true
                    setOnClickListener { closePopup() }
                }, LinearLayout.LayoutParams(dp(48), -1))
            }, LinearLayout.LayoutParams(-1, dp(48)))
            popup.addView(document.view, LinearLayout.LayoutParams(-1, 0, 1f))
            document.popupRoot = popup
        }
        documents.add(document)
        document.session.navigationDelegate = navigation(document)
        document.session.progressDelegate = progress(document)
        document.session.contentDelegate = content(document)
        document.session.promptDelegate = prompts()
        document.session.permissionDelegate = permissions()
        document.session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(session: GeckoSession, event: ContentBlocking.BlockEvent) {
                listener.onBlockedRequest()
            }
        }
        document.session.settings.useTrackingProtection = blockingEnabled
        document.view.setSession(document.session)
        container.addView(document.popupRoot ?: document.view, FrameLayout.LayoutParams(-1, -1))
        toolsExtension?.let { connectTools(document, it) }
    }

    private fun navigation(document: Document) = object : GeckoSession.NavigationDelegate {
        override fun onLocationChange(
            session: GeckoSession, url: String?,
            perms: List<GeckoSession.PermissionDelegate.ContentPermission>, hasUserGesture: Boolean
        ) {
            if (document.url != url) {
                document.port?.disconnect()
                document.port = null
            }
            document.url = url
            document.origin?.text = url?.let(Uri::parse)?.let {
                if (it.host == null) null else "${it.scheme}://${it.host}"
            } ?: "Ventana del sitio"
            if (document === primary && url != null) listener.onUrl(url)
        }

        override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
            document.canGoBack = canGoBack
        }

        override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
            document.canGoForward = canGoForward
        }

        override fun onLoadRequest(
            session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest
        ): GeckoResult<AllowOrDeny> {
            val uri = Uri.parse(request.uri)
            if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW &&
                blockPopups && !request.hasUserGesture && !request.isDirectNavigation
            ) return GeckoResult.deny()
            if (uri.scheme in setOf("tel", "mailto", "sms", "geo") && request.hasUserGesture) {
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                return GeckoResult.deny()
            }
            return GeckoResult.allow()
        }

        override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
            if (destroyed || documents.size >= 4) return GeckoResult.fromValue(null)
            val popup = createDocument()
            attach(popup)
            return GeckoResult.fromValue(popup.session)
        }
    }

    private fun progress(document: Document) = object : GeckoSession.ProgressDelegate {
        override fun onProgressChange(session: GeckoSession, progress: Int) {
            if (document === active) listener.onProgress(progress)
        }
        override fun onPageStop(session: GeckoSession, success: Boolean) {
            if (document !== active) return
            listener.onProgress(100)
            if (success && document === primary) document.url?.let(listener::onPageFinished)
        }
        override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) {
            if (!privateMode) document.state = sessionState
        }
    }

    private fun content(document: Document) = object : GeckoSession.ContentDelegate {
        override fun onTitleChange(session: GeckoSession, title: String?) {
            document.title = title
            if (document === primary) listener.onTitle(title)
        }
        override fun onCloseRequest(session: GeckoSession) {
            if (document !== primary && document === active) closePopup()
        }
        override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
            if (document !== active) return
            this@GeckoSurface.fullScreen = fullScreen
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility = if (fullScreen) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            } else originalSystemUi
        }
        override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
            offerDownload(response)
        }
        override fun onCrash(session: GeckoSession) {
            if (destroyed || document !== active) return
            Toast.makeText(activity, "La página se cerró. Volviendo a cargar…", Toast.LENGTH_SHORT).show()
            session.open(runtime)
            val state = document.state
            if (state != null) session.restoreState(state) else document.url?.let(session::loadUri)
        }
    }

    private fun prompts() = object : GeckoSession.PromptDelegate {
        override fun onAlertPrompt(
            session: GeckoSession, prompt: GeckoSession.PromptDelegate.AlertPrompt
        ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
            val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
            if (destroyed || activity.isFinishing) {
                result.complete(prompt.dismiss())
                return result
            }
            promptDialog?.cancel()
            promptDialog = AlertDialog.Builder(activity)
                .setTitle(active.url?.let { Uri.parse(it).host } ?: "Mensaje del sitio")
                .setMessage(prompt.message)
                .setPositiveButton("Aceptar", null)
                .create().apply {
                    setOnDismissListener { result.complete(prompt.dismiss()) }
                    show()
                }
            return result
        }

        override fun onFilePrompt(
            session: GeckoSession, prompt: GeckoSession.PromptDelegate.FilePrompt
        ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
            val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
            if (destroyed || pendingFile != null) {
                result.complete(prompt.dismiss())
                return result
            }
            pendingFile = { uris ->
                result.complete(
                    if (uris.isEmpty()) prompt.dismiss()
                    else prompt.confirm(activity.applicationContext, uris.toTypedArray())
                )
            }
            val types = prompt.mimeTypes.orEmpty().filter { it.contains('/') }
            val intent = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).apply {
                type = types.singleOrNull() ?: "*/*"
                if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, prompt.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE)
            }
            try {
                @Suppress("DEPRECATION")
                activity.startActivityForResult(intent, PICK_FILE)
            } catch (_: ActivityNotFoundException) {
                pendingFile = null
                result.complete(prompt.dismiss())
            }
            return result
        }
    }

    private fun permissions() = object : GeckoSession.PermissionDelegate {
        override fun onAndroidPermissionsRequest(
            session: GeckoSession, permissions: Array<out String>?, callback: GeckoSession.PermissionDelegate.Callback
        ) {
            val permitted = setOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            val requested = permissions.orEmpty()
            if (destroyed || mediaPermission != null || requested.any { it !in permitted }) {
                callback.reject()
                return
            }
            val missing = requested.filter { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) callback.grant() else {
                mediaPermission = missing to callback
                activity.requestPermissions(missing.toTypedArray(), MEDIA_PERMISSION)
            }
        }

        override fun onMediaPermissionRequest(
            session: GeckoSession,
            uri: String,
            video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
            audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
            callback: GeckoSession.PermissionDelegate.MediaCallback
        ) {
            val origin = Uri.parse(uri)
            val camera = video?.firstOrNull { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_CAMERA }
            val microphone = audio?.firstOrNull { it.source == GeckoSession.PermissionDelegate.MediaSource.SOURCE_MICROPHONE }
            if (destroyed || origin.scheme != "https" || camera == null && microphone == null) {
                callback.reject()
                return
            }
            val devices = listOfNotNull(camera?.let { "cámara" }, microphone?.let { "micrófono" }).joinToString(" y ")
            promptDialog?.cancel()
            promptDialog = AlertDialog.Builder(activity)
                .setTitle("Permiso del sitio")
                .setMessage("¿Permitir que ${origin.host} use $devices?")
                .setPositiveButton("Permitir esta vez") { _, _ -> callback.grant(camera, microphone) }
                .setNegativeButton("Bloquear") { _, _ -> callback.reject() }
                .setOnCancelListener { callback.reject() }
                .show()
        }
    }

    private fun connectTools(document: Document, extension: WebExtension) {
        document.session.webExtensionController.setMessageDelegate(
            extension, object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    val sender = port.sender
                    if (destroyed || sender.session !== document.session ||
                        sender.environmentType != WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT ||
                        sender.webExtension.id != GeckoBrowser.PAGE_TOOLS_ID
                    ) {
                        port.disconnect()
                        return
                    }
                    document.port?.disconnect()
                    document.port = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, port: WebExtension.Port) {
                            val result = message as? JSONObject ?: return
                            val reader = document.reader ?: return
                            if (document.port !== port || reader.first != result.optInt("id")) return
                            document.reader = null
                            reader.second(result.optString("text").take(120000))
                        }
                    })
                    sendZoom(document)
                }
            }, GeckoBrowser.PAGE_TOOLS_PORT
        )
    }

    private fun finishLoadingTools() {
        if (destroyed) return
        pageToolsReady = true
        val navigate = pendingNavigate
        pendingNavigate = null
        navigate?.invoke()
    }

    private fun whenReady(action: () -> Unit) {
        if (pageToolsReady) action() else pendingNavigate = action
    }

    private fun closePopup() {
        if (documents.size <= 1) return
        release(documents.removeAt(documents.lastIndex))
        (active.popupRoot ?: active.view).visibility = View.VISIBLE
        active.session.setActive(running)
    }

    private fun release(document: Document) {
        document.port?.disconnect()
        document.reader?.second?.invoke(null)
        document.reader = null
        document.view.releaseSession()
        document.session.close()
        container.removeView(document.popupRoot ?: document.view)
    }

    override fun load(url: String) { whenReady { active.session.loadUri(url) } }
    override fun reload() { active.session.reload() }
    override fun goBack(): Boolean {
        when {
            fullScreen -> active.session.exitFullScreen()
            active.canGoBack -> active.session.goBack()
            documents.size > 1 -> closePopup()
            else -> return false
        }
        return true
    }
    override fun goForward() { active.session.goForward() }
    override fun setDesktopSite(enabled: Boolean) {
        active.session.settings.userAgentMode =
            if (enabled) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        active.session.settings.viewportMode =
            if (enabled) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
    }
    override fun setPageOptions(darkPages: Boolean, blockPopups: Boolean, thirdPartyCookies: Boolean) {
        this.blockPopups = blockPopups
        runtime.settings.preferredColorScheme = if (darkPages) GeckoRuntimeSettings.COLOR_SCHEME_DARK
            else GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
        runtime.settings.contentBlocking.setCookieBehavior(
            if (thirdPartyCookies) ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            else ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
        )
    }
    override fun zoom(url: String, percent: Int) {
        if (active.url != url) return
        active.zoom = percent.coerceIn(50, 200)
        sendZoom(active)
    }

    private fun sendZoom(document: Document) {
        document.port?.postMessage(JSONObject().put("action", "zoom").put("percent", document.zoom))
    }

    override fun readText(callback: (String?) -> Unit) {
        val document = active
        val port = document.port ?: return callback(null)
        document.reader?.second?.invoke(null)
        val request = ++nextRequest
        document.reader = request to callback
        port.postMessage(JSONObject().put("action", "read").put("id", request))
        handler.postDelayed({
            if (document.reader?.first == request) {
                document.reader = null
                callback(null)
            }
        }, 1500)
    }

    override fun clearSite(url: String, callback: (Boolean) -> Unit) {
        val host = Uri.parse(url).host ?: return callback(false)
        runtime.storageController.clearDataFromHost(host, StorageController.ClearFlags.SITE_DATA)
            .accept({ callback(true) }, { callback(false) })
    }
    override fun find(query: String?, forward: Boolean) {
        active.session.finder.find(
            query, if (forward) GeckoSession.FINDER_FIND_FORWARD else GeckoSession.FINDER_FIND_BACKWARDS
        )
    }
    override fun clearMatches() = active.session.finder.clear()
    override fun saveState(state: Bundle) {
        if (!privateMode) primary.state?.let { state.putParcelable(STATE_KEY, it) }
    }
    override fun restoreState(state: Bundle): Boolean {
        @Suppress("DEPRECATION")
        val saved = state.getParcelable<GeckoSession.SessionState>(STATE_KEY) ?: return false
        if (privateMode) return false
        whenReady { primary.session.restoreState(saved) }
        return true
    }
    override fun onPause() {
        running = false
        active.session.setActive(false)
    }
    override fun onResume() {
        running = true
        active.session.setActive(true)
    }
    override fun destroy() {
        destroyed = true
        pendingNavigate = null
        promptDialog?.cancel()
        promptDialog = null
        pendingFile?.invoke(emptyList())
        pendingFile = null
        pendingDownload?.close()
        pendingDownload = null
        mediaPermission?.second?.reject()
        mediaPermission = null
        documents.asReversed().forEach(::release)
        documents.clear()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode == SAVE_DOWNLOAD) {
            val download = pendingDownload
            pendingDownload = null
            val destination = data?.data
            if (resultCode == Activity.RESULT_OK && destination != null && download != null) {
                download.save(activity, destination)
            } else download?.close()
            return true
        }
        if (requestCode != PICK_FILE) return false
        val finish = pendingFile
        pendingFile = null
        val clip = data?.clipData
        val uris = when {
            resultCode != Activity.RESULT_OK -> emptyList()
            clip != null -> (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
            else -> listOfNotNull(data?.data)
        }
        finish?.invoke(uris)
        return true
    }

    override fun onRequestPermissionsResult(requestCode: Int): Boolean {
        if (requestCode != MEDIA_PERMISSION) return false
        val result = mediaPermission
        mediaPermission = null
        if (result != null) {
            val (requested, callback) = result
            if (requested.all { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) callback.grant()
            else callback.reject()
        }
        return true
    }

    private fun offerDownload(response: WebResponse) {
        val body = response.body ?: return
        if (destroyed || pendingDownload != null) {
            body.close()
            return
        }
        val mime = response.headers["content-type"]?.substringBefore(';') ?: "application/octet-stream"
        val name = android.webkit.URLUtil.guessFileName(response.uri, response.headers["content-disposition"], mime)
        pendingDownload = Download(body)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).apply {
            type = mime
            putExtra(Intent.EXTRA_TITLE, name)
        }
        try {
            @Suppress("DEPRECATION")
            activity.startActivityForResult(intent, SAVE_DOWNLOAD)
        } catch (_: ActivityNotFoundException) {
            pendingDownload?.close()
            pendingDownload = null
        }
    }

    private class Download(private val stream: java.io.InputStream) {
        fun save(activity: Activity, destination: Uri) {
            Thread {
                val saved = runCatching {
                    stream.use { input ->
                        checkNotNull(activity.contentResolver.openOutputStream(destination)).use { output ->
                            input.copyTo(output)
                        }
                    }
                }.isSuccess
                activity.runOnUiThread {
                    if (!activity.isDestroyed) Toast.makeText(
                        activity, if (saved) "Descarga guardada" else "La descarga falló", Toast.LENGTH_SHORT
                    ).show()
                }
            }.start()
        }
        fun close() { runCatching { stream.close() } }
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private companion object {
        const val STATE_KEY = "arion.gecko.session"
        const val PICK_FILE = 7310
        const val MEDIA_PERMISSION = 7311
        const val SAVE_DOWNLOAD = 7312
    }
}
