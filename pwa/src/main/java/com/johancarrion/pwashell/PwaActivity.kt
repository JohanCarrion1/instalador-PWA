package com.johancarrion.pwashell

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.widget.FrameLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.johancarrion.core.ContentBlocker
import com.johancarrion.core.SeedProtocol
import com.johancarrion.core.WebHost
import org.json.JSONObject

/**
 * App instalada: abre una sola PWA a pantalla completa, sin barra de direcciones.
 * Nombre y URL salen de assets/pwa.json (lo escribe el navegador al generar el APK).
 * En el primer arranque recibe la sesión iniciada en el navegador (cookies + localStorage).
 */
class PwaActivity : Activity(), WebHost.Listener {
    private lateinit var host: WebHost
    private lateinit var startUrl: String
    private var barColor = Color.BLACK
    private var seedScript: ScriptHandler? = null
    private var seeding = false
    private var mimoFallback = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cfg = JSONObject(assets.open("pwa.json").bufferedReader().use { it.readText() })
        startUrl = cfg.getString("url")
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
        if (isMimo(startUrl)) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(host.web, MIMO_LAYOUT, setOf(MIMO_ORIGIN))
            } else {
                mimoFallback = true
            }
        }
        host.normalSystemUiFlags = flags
        setContentView(root)

        val prefs = getSharedPreferences("pwa", MODE_PRIVATE)
        if (!prefs.getBoolean("seeded", false)) {
            SeedProtocol.take(this)?.let { applySeed(JSONObject(it)) }
        }

        if (savedInstanceState != null) host.web.restoreState(savedInstanceState) else host.load(startUrl)
    }

    /** Pone en esta app la sesión que el usuario ya había iniciado en el navegador. */
    private fun applySeed(seed: JSONObject) {
        seeding = true
        val cm = CookieManager.getInstance()
        val hosts = seed.optJSONArray("cookies")
        if (hosts != null) {
            for (i in 0 until hosts.length()) {
                val h = hosts.getJSONObject(i)
                val url = "https://" + h.getString("host")
                for (pair in h.getString("cookie").split("; ")) {
                    if (pair.isBlank()) continue
                    cm.setCookie(url, "$pair; Path=/; Max-Age=31536000; Secure; SameSite=None")
                }
            }
            cm.flush()
        }

        // localStorage / sessionStorage: se escriben al inicio del documento, antes de que corra la página
        val origin = seed.optString("origin")
        val local = seed.optJSONObject("local")
        val session = seed.optJSONObject("session")
        if (origin.isNotEmpty() && (local != null || session != null) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) {
            val js = "(function(){try{if(location.origin!==${JSONObject.quote(origin)})return;" +
                "if(localStorage.getItem('__pwa_seed'))return;" +
                "var l=${local ?: "{}"};for(var k in l)localStorage.setItem(k,l[k]);" +
                "var s=${session ?: "{}"};for(var k in s)sessionStorage.setItem(k,s[k]);" +
                "localStorage.setItem('__pwa_seed','1');}catch(e){}})();"
            seedScript = WebViewCompat.addDocumentStartJavaScript(host.web, js, setOf(origin))
        }
    }

    override fun onPageFinished(url: String) {
        if (mimoFallback && isMimo(url)) host.web.evaluateJavascript(MIMO_LAYOUT, null)
        if (!seeding) return
        seeding = false
        seedScript?.remove()
        seedScript = null
        getSharedPreferences("pwa", MODE_PRIVATE).edit().putBoolean("seeded", true).apply()
        SeedProtocol.done(this) // el navegador borra la sesión que tenía guardada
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
        host.web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!host.onActivityResult(requestCode, resultCode, data)) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (!host.onRequestPermissionsResult(requestCode)) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!host.goBack()) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onPause() {
        host.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        host.onResume()
    }

    override fun onDestroy() {
        host.destroy()
        super.onDestroy()
    }

    private fun isMimo(url: String): Boolean = Uri.parse(url).let {
        it.scheme == "https" && it.host.equals("aistudio.xiaomimimo.com", ignoreCase = true) &&
            (it.port == -1 || it.port == 443)
    }

    private companion object {
        const val MIMO_ORIGIN = "https://aistudio.xiaomimimo.com"
        val MIMO_LAYOUT = """
            (() => {
              if (window !== top || location.origin !== 'https://aistudio.xiaomimimo.com') return;
              function apply() {
                if (document.getElementById('mimo-response-layout')) return;
                const style = document.createElement('style');
                style.id = 'mimo-response-layout';
                style.textContent = `
                  @media (max-width: 650px) {
                    main :is(.markdown, .prose, [data-message-author-role="assistant"], [data-role="assistant"]) {
                      inline-size: auto !important;
                      min-inline-size: 0 !important;
                      max-inline-size: 100% !important;
                    }
                    main :is(.markdown, .prose, [data-message-author-role="assistant"], [data-role="assistant"]) :is(p, li):not(pre *) {
                      white-space: normal !important;
                      word-break: normal !important;
                      overflow-wrap: break-word !important;
                      text-wrap: wrap !important;
                    }
                  }
                `;
                (document.head || document.documentElement).appendChild(style);
              }
              if (document.head) apply();
              else document.addEventListener('DOMContentLoaded', apply, { once: true });
            })()
        """.trimIndent()
    }
}
