package com.johancarrion.instaladorpwa

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import com.johancarrion.core.ContentBlocker
import com.johancarrion.core.PageZoom
import com.johancarrion.core.WebHost
import org.json.JSONArray

/** One browser document with the operations used by Arion's tabs and shared web apps. */
internal interface BrowserSurface {
    val view: View
    val url: String?
    val title: String?
    var blockingEnabled: Boolean
    val canGoBack: Boolean
    val canGoForward: Boolean

    fun load(url: String)
    fun reload()
    fun goBack(): Boolean
    fun goForward()
    fun setDesktopSite(enabled: Boolean)
    fun setPageOptions(darkPages: Boolean, blockPopups: Boolean, thirdPartyCookies: Boolean)
    fun zoom(url: String, percent: Int)
    fun readText(callback: (String?) -> Unit)
    fun clearSite(url: String, callback: (Boolean) -> Unit)
    fun find(query: String?, forward: Boolean)
    fun clearMatches()
    fun saveState(state: Bundle)
    fun restoreState(state: Bundle): Boolean
    fun onPause()
    fun onResume()
    fun destroy()
    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean
    fun onRequestPermissionsResult(requestCode: Int): Boolean
}

internal class WebViewSurface(
    activity: Activity,
    container: FrameLayout,
    listener: WebHost.Listener,
    blocker: ContentBlocker?,
    profileName: String? = null,
) : BrowserSurface {
    private val host = WebHost(activity, container, listener, blocker, profileName)
    private val web = host.web
    private val pageZoom = PageZoom(web)
    override val view get() = web
    override val url get() = web.url
    override val title get() = web.title
    override val canGoBack get() = web.canGoBack()
    override val canGoForward get() = web.canGoForward()
    override var blockingEnabled
        get() = host.blockingEnabled
        set(value) { host.blockingEnabled = value }

    init {
        web.setBackgroundColor(BrowserChrome.background)
        web.settings.useWideViewPort = true
    }

    fun configurePinchZoom(url: () -> String?, level: (String) -> Int, save: (String, Int) -> Unit) =
        enablePagePinchZoom(web, url, level, pageZoom::apply, save)

    override fun load(url: String) = host.load(url)
    override fun reload() = host.reload()
    override fun goBack() = host.goBack()
    override fun goForward() = web.goForward()
    override fun setDesktopSite(enabled: Boolean) = host.setDesktopSite(enabled)
    override fun setPageOptions(darkPages: Boolean, blockPopups: Boolean, thirdPartyCookies: Boolean) =
        host.setPageOptions(darkPages, blockPopups, thirdPartyCookies)
    override fun zoom(url: String, percent: Int) = pageZoom.apply(url, percent)

    override fun readText(callback: (String?) -> Unit) {
        web.evaluateJavascript(
            "(document.querySelector('article, main, [role=main]') || document.body)?.innerText?.slice(0, 120000)"
        ) { encoded ->
            callback(runCatching { JSONArray("[$encoded]").optString(0).takeUnless { it == "null" } }.getOrNull())
        }
    }

    override fun clearSite(url: String, callback: (Boolean) -> Unit) {
        val uri = android.net.Uri.parse(url)
        host.deleteOrigin("${uri.scheme}://${uri.encodedAuthority}")
        web.evaluateJavascript(
            "void (async () => {" +
                "try { localStorage.clear(); sessionStorage.clear(); } catch (_) {}" +
                "try { for (const key of await caches.keys()) await caches.delete(key); } catch (_) {}" +
                "})()"
        ) { callback(true) }
    }

    override fun find(query: String?, forward: Boolean) {
        if (query == null) web.findNext(forward) else web.findAllAsync(query)
    }
    override fun clearMatches() = web.clearMatches()
    override fun saveState(state: Bundle) { web.saveState(state) }
    override fun restoreState(state: Bundle) = web.restoreState(state) != null
    override fun onPause() = host.onPause()
    override fun onResume() = host.onResume()
    override fun destroy() = host.destroy()
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) =
        host.onActivityResult(requestCode, resultCode, data)
    override fun onRequestPermissionsResult(requestCode: Int) = host.onRequestPermissionsResult(requestCode)
}
