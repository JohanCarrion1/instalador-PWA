package com.johancarrion.instaladorpwa

import android.app.Activity
import android.app.ActivityManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import com.johancarrion.core.ArionLinks
import com.johancarrion.core.ContentBlocker
import com.johancarrion.core.PageZoom
import com.johancarrion.core.WebHost

/** Una tarea web con el mismo perfil de navegación que las pestañas normales de Arion. */
class PwaActivity : Activity(), WebHost.Listener {
    private lateinit var host: BrowserSurface
    private lateinit var startUrl: String
    private lateinit var titleView: TextView
    private val renderer by lazy { BrowserPreferences(this).renderer }
    private val siteZoom by lazy { SiteZoom(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data ?: return finish()
        val url = uri.toString()
        if (!isWebUrl(uri)) return finish()
        val store = PwaStore(this)
        val linked = store.linked(url)
        val shortcut = store.all().firstOrNull { it.url == url }
        if (intent.action == ArionLinks.OPEN_WEB_APP && linked == null) return finish()
        if (linked == null && shortcut == null) return finish()

        startUrl = url
        val name = if (intent.action == ArionLinks.OPEN_WEB_APP) linked?.name else shortcut?.name
        val color = (if (intent.action == ArionLinks.OPEN_WEB_APP) linked?.color else shortcut?.color)
            ?: 0xFF101329.toInt()
        val icon = shortcut?.let { BitmapFactory.decodeFile(store.iconFile(it.id).path) }
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(name ?: uri.host, icon, color))
        window.statusBarColor = color
        window.navigationBarColor = 0xFF101329.toInt()

        val viewport = FrameLayout(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101329.toInt())
        }
        titleView = TextView(this).apply {
            text = uri.host
            textSize = 14f
            setTextColor(0xFFF5F4FF.toInt())
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(16), 0, 0, 0)
        }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(titleView, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Button(this@PwaActivity, null, android.R.attr.borderlessButtonStyle).apply {
                text = "⋮"
                contentDescription = "Opciones de la app web"
                setOnClickListener { showMenu(it) }
            }, LinearLayout.LayoutParams(dp(52), dp(48)))
        })
        root.addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        val rules = getSharedPreferences("content-filters", MODE_PRIVATE).getStringSet("rules", emptySet()).orEmpty()
        host = if (renderer == BrowserRenderer.GECKO) GeckoSurface(this, viewport, this, privateMode = false)
            else WebViewSurface(this, viewport, this, ContentBlocker(rules.toSet()))
        host.blockingEnabled = if (intent.action == ArionLinks.OPEN_WEB_APP) linked?.blockAds == true
            else getSharedPreferences("browser-protection", MODE_PRIVATE).getBoolean("enabled", true)
        val prefs = BrowserPreferences(this)
        host.setPageOptions(prefs.darkPages, prefs.blockPopups, prefs.thirdPartyCookies)
        if (savedInstanceState == null || !host.restoreState(savedInstanceState)) host.load(url)
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Abrir en Arion").setOnMenuItemClickListener {
                val current = host.url?.takeIf { isWebUrl(Uri.parse(it)) } ?: startUrl
                startActivity(ArionLinks.browser(current, packageName))
                true
            }
            menu.add("Recargar").setOnMenuItemClickListener { host.reload(); true }
            menu.add("Volver al inicio de la app").setOnMenuItemClickListener { host.load(startUrl); true }
            show()
        }
    }

    override fun onUrl(url: String) {
        titleView.text = Uri.parse(url).host.orEmpty()
    }

    override fun onPageFinished(url: String) {
        val saved = siteZoom.savedLevel(url)
        val fallback = if (PageZoom.siteHost(url) == PageZoom.siteHost(startUrl)) {
            intent.getIntExtra(PageZoom.EXTRA, PageZoom.DEFAULT)
        } else PageZoom.DEFAULT
        host.zoom(url, saved ?: fallback)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::host.isInitialized) host.saveState(outState)
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!::host.isInitialized || !host.onActivityResult(requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (!::host.isInitialized || !host.onRequestPermissionsResult(requestCode)) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (!::host.isInitialized || !host.goBack()) super.onBackPressed()
    }

    override fun onPause() {
        if (::host.isInitialized) host.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::host.isInitialized) {
            val prefs = BrowserPreferences(this)
            if (prefs.renderer != renderer) {
                recreate()
                return
            }
            host.onResume()
            host.setPageOptions(prefs.darkPages, prefs.blockPopups, prefs.thirdPartyCookies)
            host.url?.let(::onPageFinished)
        }
    }

    override fun onDestroy() {
        if (::host.isInitialized) host.destroy()
        super.onDestroy()
    }

    private fun isWebUrl(uri: Uri): Boolean =
        uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank() && uri.userInfo == null

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    companion object {
        const val EXTRA_NAME = "pwa_name"
        const val EXTRA_ID = "pwa_id"
        const val EXTRA_COLOR = "pwa_color"
    }
}
