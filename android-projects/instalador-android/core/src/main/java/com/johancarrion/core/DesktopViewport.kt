package com.johancarrion.core

import android.net.Uri
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class DesktopViewport(private val web: WebView, startUrl: String) {
    private val origin = httpsOrigin(startUrl)
    private var active = false
    private var handler: ScriptHandler? = null
    private val script by lazy {
        web.resources.openRawResource(R.raw.arion_desktop_viewport)
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun setEnabled(enabled: Boolean) {
        if (active == enabled) return
        active = enabled
        handler?.remove()
        handler = if (enabled && origin != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, script, setOf(origin))
        } else null
    }

    fun onPageFinished(url: String) {
        if (active && handler == null && origin != null && origin == httpsOrigin(url)) {
            web.evaluateJavascript(script, null)
        }
    }

    private fun httpsOrigin(url: String): String? {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.encodedUserInfo != null) return null
        val hostname = uri.host ?: return null
        return if (uri.port in listOf(-1, 443)) "https://$hostname" else "https://$hostname:${uri.port}"
    }
}
