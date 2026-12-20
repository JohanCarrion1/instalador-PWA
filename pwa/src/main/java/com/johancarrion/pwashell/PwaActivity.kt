package com.johancarrion.pwashell

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.johancarrion.core.ArionLinks
import com.johancarrion.core.ContentBlocker
import com.johancarrion.core.PageZoom
import com.johancarrion.core.WebHost
import org.json.JSONObject

/**
 * App instalada: abre una sola PWA a pantalla completa, sin barra de direcciones.
 * Nombre y URL salen de assets/pwa.json (lo escribe el navegador al generar el APK).
 * Si se configuró con sesión compartida, abre una tarea web en el perfil normal de Arion.
 */
class PwaActivity : Activity(), WebHost.Listener {
    private lateinit var host: WebHost
    private lateinit var pageZoom: PageZoom
    private var inheritedZoom = PageZoom.DEFAULT
    private lateinit var startUrl: String
    private lateinit var installerPackage: String
    private var viewportFallbackOrigin: String? = null
    private var barColor = Color.BLACK

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cfg = JSONObject(assets.open("pwa.json").bufferedReader().use { it.readText() })
        startUrl = cfg.getString("url")
        installerPackage = ArionLinks.installerPackage(cfg.optString(ArionLinks.CONFIG_PACKAGE))
        if (cfg.optBoolean("shareSession")) {
            try {
                startActivity(ArionLinks.webApp(startUrl, installerPackage))
                finish()
                return
            } catch (_: ActivityNotFoundException) {
                AlertDialog.Builder(this)
                    .setTitle("Arion no está disponible")
                    .setMessage("Abre el sitio en modo independiente o instala Arion para compartir su sesión.")
                    .setPositiveButton("Abrir independiente") { _, _ -> openStandalone(cfg, savedInstanceState) }
                    .setNegativeButton("Cerrar") { _, _ -> finish() }
                    .setOnCancelListener { finish() }
                    .show()
                return
            }
        }
        openStandalone(cfg, savedInstanceState)
    }

    private fun openStandalone(cfg: JSONObject, savedInstanceState: Bundle?) {
        inheritedZoom = PageZoom.limit(cfg.optInt(PageZoom.CONFIG_KEY, PageZoom.DEFAULT))
        barColor = runCatching { Color.parseColor(cfg.optString("theme", "#202124")) }.getOrDefault(Color.parseColor("#202124"))
        barColor = barColor or 0xFF000000.toInt()

        window.statusBarColor = barColor
        window.navigationBarColor = barColor
        val flags = barIconFlags()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = flags

        val root = FrameLayout(this).apply { setBackgroundColor(barColor) }
        val blocker = if (cfg.optBoolean("blockAds")) {
            val entries = cfg.optJSONArray("filterRules")
            val rules = if (entries == null) emptyList() else List(entries.length()) { entries.getString(it) }
            ContentBlocker(rules)
        } else null
        val desktopSite = cfg.optBoolean("desktopSite")
        val retainWebViewIdentity = cfg.optBoolean("retainWebViewIdentity", desktopSite)
        host = WebHost(this, root, this, blocker, retainWebViewIdentity = retainWebViewIdentity)
        if (!desktopSite || cfg.has(PageZoom.CONFIG_KEY)) pageZoom = PageZoom(host.web)
        if (desktopSite) configureDesktopSite()
        if (cfg.has(PageZoom.CONFIG_KEY)) host.web.settings.useWideViewPort = true
        host.normalSystemUiFlags = flags
        setContentView(root)

        if (savedInstanceState == null || host.web.restoreState(savedInstanceState) == null) host.load(startUrl)
    }

    override fun onPageFinished(url: String) {
        if (viewportFallbackOrigin == httpsOrigin(url) && viewportFallbackOrigin != null) {
            host.web.evaluateJavascript(DESKTOP_VIEWPORT, null)
        }
        syncZoom(url)
    }

    private fun configureDesktopSite() {
        host.setDesktopSite(true)
        val origin = httpsOrigin(startUrl) ?: return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(host.web, DESKTOP_VIEWPORT, setOf(origin))
        } else {
            viewportFallbackOrigin = origin
        }
    }

    private fun httpsOrigin(url: String): String? {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.encodedUserInfo != null) return null
        val hostname = uri.host ?: return null
        return if (uri.port in listOf(-1, 443)) "https://$hostname" else "https://$hostname:${uri.port}"
    }

    private fun barIconFlags(): Int {
        val light = (0.299 * Color.red(barColor) + 0.587 * Color.green(barColor) + 0.114 * Color.blue(barColor)) / 255 > 0.6
        if (!light) return 0
        @Suppress("DEPRECATION")
        return View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::host.isInitialized) host.web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!::host.isInitialized || !host.onActivityResult(requestCode, resultCode, data)) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (!::host.isInitialized || !host.onRequestPermissionsResult(requestCode)) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!::host.isInitialized || !host.goBack()) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onPause() {
        if (::host.isInitialized) host.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::host.isInitialized) {
            host.onResume()
            host.web.url?.let(::syncZoom)
        }
    }

    private fun syncZoom(url: String) {
        if (!::pageZoom.isInitialized) return
        if (PageZoom.siteHost(url) != PageZoom.siteHost(startUrl)) return
        val percent = PageZoom.installedLevel(this, startUrl, installerPackage) ?: inheritedZoom
        pageZoom.apply(url, percent)
    }

    override fun onDestroy() {
        if (::host.isInitialized) host.destroy()
        super.onDestroy()
    }

    private companion object {
        // Qwen y Dola declaran una ventana móvil incluso con identidad de escritorio.
        val DESKTOP_VIEWPORT = """
            (() => {
              const adjustViewport = () => {
                const viewport = document.querySelector('meta[name="viewport"]');
                if (!viewport) return false;
                viewport.content = 'width=980,viewport-fit=cover';
                return true;
              };
              if (adjustViewport() || document.readyState !== 'loading') return;
              const observer = new MutationObserver(() => {
                if (adjustViewport()) observer.disconnect();
              });
              observer.observe(document, { childList: true, subtree: true });
              document.addEventListener('DOMContentLoaded', () => observer.disconnect(), { once: true });
            })();
        """.trimIndent()
    }
}
