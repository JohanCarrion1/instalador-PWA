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
    private var barColor = Color.BLACK

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cfg = JSONObject(assets.open("pwa.json").bufferedReader().use { it.readText() })
        startUrl = cfg.getString("url")
        if (cfg.optBoolean("shareSession")) {
            try {
                val browser = cfg.getString("browserPackage")
                val uri = Uri.parse(startUrl)
                if (!uri.scheme.equals("https", true) && !uri.scheme.equals("http", true)) {
                    finish()
                    return
                }
                startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(browser)
                    putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                finish()
                return
            } catch (_: ActivityNotFoundException) {
                AlertDialog.Builder(this)
                    .setTitle("El navegador no está disponible")
                    .setMessage("Abre el sitio en modo independiente o vuelve a instalar el navegador para compartir su sesión.")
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
        host = WebHost(this, root, this, blocker)
        pageZoom = PageZoom(host.web)
        if (cfg.has(PageZoom.CONFIG_KEY)) host.web.settings.useWideViewPort = true
        host.normalSystemUiFlags = flags
        setContentView(root)

        if (savedInstanceState == null || host.web.restoreState(savedInstanceState) == null) host.load(startUrl)
    }

    override fun onPageFinished(url: String) = syncZoom(url)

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
        if (PageZoom.siteHost(url) != PageZoom.siteHost(startUrl)) return
        val percent = PageZoom.installedLevel(this, startUrl) ?: inheritedZoom
        pageZoom.apply(url, percent)
    }

    override fun onDestroy() {
        if (::host.isInitialized) host.destroy()
        super.onDestroy()
    }
}
