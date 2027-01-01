package com.johancarrion.core

import android.content.Context
import android.net.Uri
import android.webkit.WebView
import org.json.JSONObject
import java.util.Locale

class PageZoom(private val web: WebView) {
    private val script by lazy {
        web.resources.openRawResource(R.raw.arion_page_zoom)
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    fun apply(url: String, percent: Int) {
        val host = siteHost(url) ?: return
        web.evaluateJavascript("($script)(${limit(percent)}, ${JSONObject.quote(host)});", null)
    }

    companion object {
        const val DEFAULT = 100
        const val CONFIG_KEY = "pageZoom"
        const val EXTRA = "com.johancarrion.instaladorpwa.PAGE_ZOOM"
        const val METHOD_LEVEL = "level"
        fun installedLevel(context: Context, startUrl: String, installerPackage: String): Int? = try {
            val provider = Uri.parse("content://$installerPackage.site-zoom")
            context.contentResolver.call(provider, METHOD_LEVEL, startUrl, null)
                ?.getInt(CONFIG_KEY, DEFAULT)?.let(::limit)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }

        fun limit(percent: Int): Int = percent.coerceIn(50, 200)

        fun siteHost(url: String): String? {
            val uri = Uri.parse(url)
            if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) return null
            return uri.host?.trimEnd('.')?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        }
    }
}
