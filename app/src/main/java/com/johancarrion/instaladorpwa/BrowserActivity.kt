package com.johancarrion.instaladorpwa

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.johancarrion.core.ContentBlocker
import com.johancarrion.core.WebHost
import java.net.URLEncoder

class BrowserActivity : Activity(), WebHost.Listener {
    private lateinit var host: WebHost
    private lateinit var page: FrameLayout
    private lateinit var home: FrameLayout
    private lateinit var address: EditText
    private lateinit var tabsButton: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var blockedLabel: TextView
    private var currentUrl: String? = null
    private var currentTitle: String? = null
    private var blocked = 0
    private val tabs = mutableListOf<String?>()
    private var activeTab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = SURFACE
        window.navigationBarColor = SURFACE

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BACKGROUND)
        }
        root.addView(topBar(), LinearLayout.LayoutParams(MATCH, dp(62)))
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        root.addView(progressBar, LinearLayout.LayoutParams(MATCH, dp(2)))

        val content = FrameLayout(this)
        page = FrameLayout(this).apply { setBackgroundColor(BACKGROUND) }
        content.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
        home = buildHome()
        content.addView(home, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(bottomBar(), LinearLayout.LayoutParams(MATCH, dp(62)))
        setContentView(root)

        host = WebHost(this, page, this, ContentBlocker(emptySet()))
        host.web.setBackgroundColor(BACKGROUND)
        host.web.settings.useWideViewPort = true

        tabs += null
        val restored = savedInstanceState?.getBundle("browser")?.let { host.web.restoreState(it) }
        when {
            restored != null -> {
                restored.currentItem?.url?.let(::onUrl)
                showPage()
            }
            intent.action == Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                navigate(Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(shared)?.value ?: shared)
            }
            else -> showHome()
        }
    }

    private fun topBar(): View {
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setBackgroundColor(SURFACE)
        }
        val capsule = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(OMNIBOX, 14)
            setPadding(dp(10), 0, dp(4), 0)
        }
        capsule.addView(TextView(this).apply {
            text = "A"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(ACCENT, 20)
        }, LinearLayout.LayoutParams(dp(30), dp(30)))
        address = EditText(this).apply {
            hint = "Buscar con Google o escribir una URL"
            setHintTextColor(MUTED)
            setTextColor(Color.WHITE)
            textSize = 16f
            setSingleLine()
            setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            background = null
            setPadding(dp(9), 0, dp(4), 0)
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_GO) return@setOnEditorActionListener false
                navigate(text.toString())
                true
            }
        }
        capsule.addView(address, LinearLayout.LayoutParams(0, MATCH, 1f))
        capsule.addView(iconButton("◆", "Protección") { showProtection() }, LinearLayout.LayoutParams(dp(42), MATCH))
        bar.addView(capsule, LinearLayout.LayoutParams(0, MATCH, 1f))
        return bar
    }

    private fun buildHome(): FrameLayout {
        val frame = FrameLayout(this).apply { setBackgroundColor(BACKGROUND) }
        frame.addView(ImageView(this).apply {
            setImageResource(R.drawable.arion_galaxy)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.35f
        }, FrameLayout.LayoutParams(MATCH, MATCH))

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
        }
        column.addView(TextView(this).apply {
            text = "Arion"
            textSize = 30f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
        })
        column.addView(label("Navega rápido. Instala cualquier web.", 15f, LIGHT_MUTED), margin(3))

        val privacy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = rounded(CARD, 20)
        }
        privacy.addView(label("◆  Protección de privacidad", 16f, Color.WHITE).apply {
            setTypeface(typeface, Typeface.BOLD)
        })
        blockedLabel = label("0 rastreadores y anuncios bloqueados en esta sesión", 14f, LIGHT_MUTED).apply {
            setPadding(0, dp(12), 0, 0)
        }
        privacy.addView(blockedLabel)
        column.addView(privacy, margin(24))
        column.addView(label("Accesos rápidos", 16f, Color.WHITE).apply {
            setTypeface(typeface, Typeface.BOLD)
        }, margin(24))

        val shortcuts = LinearLayout(this).apply { gravity = Gravity.CENTER }
        shortcuts.addView(shortcut("G", "Google", "https://www.google.com"), weighted())
        shortcuts.addView(shortcut("M", "MiMo", "https://mimo.mi.com/studio/#/c"), weighted())
        shortcuts.addView(shortcut("Y", "YouTube", "https://m.youtube.com"), weighted())
        column.addView(shortcuts, margin(12))
        column.addView(Button(this).apply {
            text = "＋  Nueva pestaña"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            background = rounded(ACCENT, 16)
            setOnClickListener { newTab() }
        }, margin(28, 52))

        frame.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(column)
        }, FrameLayout.LayoutParams(MATCH, MATCH))
        return frame
    }

    private fun bottomBar(): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        setBackgroundColor(SURFACE)
        setPadding(dp(5), dp(4), dp(5), dp(4))
        addView(iconButton("⌂", "Inicio") { showHome() }, weighted())
        addView(iconButton("☆", "Favoritos") { showBookmarks() }, weighted())
        addView(iconButton("⌕", "Buscar") { address.requestFocus(); keyboard(true) }, weighted())
        tabsButton = iconButton("1", "Pestañas") { showTabs() }
        addView(tabsButton, weighted())
        addView(iconButton("⋮", "Menú") { showMenu(it) }, weighted())
    }

    private fun shortcut(letter: String, title: String, url: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        setOnClickListener { navigate(url) }
        addView(label(letter, 21f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(OMNIBOX, 36)
        }, LinearLayout.LayoutParams(dp(58), dp(58)))
        addView(label(title, 13f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(7), 0, 0)
        })
    }

    private fun showMenu(anchor: View) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(MENU, 24)
        }
        val popup = PopupWindow(panel, dp(320), ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            elevation = dp(12).toFloat()
            isOutsideTouchable = true
        }
        fun item(symbol: String, title: String, enabled: Boolean = true, action: () -> Unit) {
            panel.addView(label("$symbol   $title", 17f, if (enabled) Color.WHITE else MUTED).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(11), dp(12), dp(11))
                isEnabled = enabled
                setOnClickListener { popup.dismiss(); action() }
            }, LinearLayout.LayoutParams(MATCH, dp(50)))
        }
        item("＋", "Nueva pestaña") { newTab() }
        item("☆", "Añadir a favoritos", currentUrl != null) { addBookmark() }
        item("↶", "Historial") { showHistory() }
        item("↓", "Descargas") { openDownloads() }
        divider(panel)
        item("⌕", "Buscar en la página", currentUrl != null) { findInPage() }
        item("▣", "Instalar y crear acceso directo", currentUrl != null) { openInstaller(currentUrl) }
        item("↻", "Recargar", currentUrl != null) { host.reload() }
        item("→", "Adelante", host.web.canGoForward()) { host.goForward() }
        divider(panel)
        item("⚙", "Configuración") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        popup.showAtLocation(anchor, Gravity.END or Gravity.BOTTOM, dp(12), dp(70))
    }

    private fun newTab() {
        if (tabs.size >= 12) {
            Toast.makeText(this, "Límite de 12 pestañas", Toast.LENGTH_SHORT).show()
            return
        }
        tabs += null
        activeTab = tabs.lastIndex
        tabsButton.text = tabs.size.toString()
        currentUrl = null
        currentTitle = null
        showHome()
        address.requestFocus()
        keyboard(true)
    }

    private fun showTabs() {
        val entries = tabs.mapIndexed { index, url ->
            if (index == activeTab) "●  ${url ?: "Nueva pestaña"}" else "○  ${url ?: "Nueva pestaña"}"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Pestañas (${tabs.size})").setItems(entries) { _, which ->
            activeTab = which
            tabs[which]?.let(::navigate) ?: showHome()
        }.setPositiveButton("Nueva") { _, _ -> newTab() }
            .setNegativeButton("Cerrar actual") { _, _ -> closeCurrentTab() }.show()
    }

    private fun closeCurrentTab() {
        tabs.removeAt(activeTab.coerceAtMost(tabs.lastIndex))
        if (tabs.isEmpty()) tabs += null
        activeTab = activeTab.coerceAtMost(tabs.lastIndex)
        tabsButton.text = tabs.size.toString()
        tabs[activeTab]?.let(::navigate) ?: showHome()
    }

    private fun addBookmark() {
        val url = currentUrl ?: return
        val values = bookmarks().toMutableSet().apply { add(entry(currentTitle, url)) }
        prefs().edit().putStringSet("bookmarks", values).apply()
        Toast.makeText(this, "Añadido a favoritos", Toast.LENGTH_SHORT).show()
    }

    private fun showBookmarks() = showSavedList("Favoritos", bookmarks().toList(), false)
    private fun showHistory() = showSavedList("Historial", history(), true)

    private fun showSavedList(title: String, entries: List<String>, clearable: Boolean) {
        if (entries.isEmpty()) {
            Toast.makeText(this, "$title vacío", Toast.LENGTH_SHORT).show()
            return
        }
        val names = entries.map { it.substringBefore(SEPARATOR).ifBlank { it.substringAfter(SEPARATOR) } }.toTypedArray()
        val dialog = AlertDialog.Builder(this).setTitle(title).setItems(names) { _, which ->
            navigate(entries[which].substringAfter(SEPARATOR))
        }.setPositiveButton("Cerrar", null)
        if (clearable) dialog.setNegativeButton("Borrar historial") { _, _ -> prefs().edit().remove("history").apply() }
        dialog.show()
    }

    private fun findInPage() {
        val input = EditText(this).apply { hint = "Texto que buscas"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("Buscar en la página").setView(input)
            .setPositiveButton("Buscar") { _, _ -> host.web.findAllAsync(input.text.toString()) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun showProtection() {
        AlertDialog.Builder(this).setTitle("Protección de Arion")
            .setMessage("$blocked solicitudes de anuncios y rastreadores bloqueadas en esta sesión.")
            .setPositiveButton("Listas de bloqueo") { _, _ -> openInstaller(null) }
            .setNegativeButton("Cerrar", null).show()
    }

    private fun openDownloads() {
        runCatching { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
            .onFailure { Toast.makeText(this, "No se pudo abrir Descargas", Toast.LENGTH_SHORT).show() }
    }

    private fun navigate(input: String) {
        val query = input.trim()
        if (query.isEmpty()) return
        val url = when {
            isWebUrl(query) -> Uri.parse(query).normalizeScheme().toString()
            !query.any(Char::isWhitespace) && Patterns.WEB_URL.matcher(query).matches() && !query.contains("://") -> "https://$query"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}&ie=UTF-8"
        }
        keyboard(false)
        showPage()
        onUrl(url)
        host.load(url)
    }

    private fun isWebUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        return (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null && url.none(Char::isWhitespace)
    }

    private fun openInstaller(url: String?) = startActivity(Intent(this, MainActivity::class.java).apply {
        if (url != null) {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, url)
        }
    })

    private fun showHome() {
        home.visibility = View.VISIBLE
        address.setText("")
        address.hint = "Buscar con Google o escribir una URL"
    }

    private fun showPage() { home.visibility = View.GONE }

    override fun onUrl(url: String) {
        if (!isWebUrl(url)) return
        currentUrl = url
        tabs[activeTab] = url
        if (!address.hasFocus()) address.setText(Uri.parse(url).host ?: url)
    }

    override fun onTitle(title: String?) { currentTitle = title }

    override fun onPageFinished(url: String) {
        val values = history().filterNot { it.substringAfter(SEPARATOR) == url }.toMutableList()
        values.add(0, entry(currentTitle, url))
        prefs().edit().putString("history", values.take(60).joinToString(RECORD_SEPARATOR)).apply()
    }

    override fun onProgress(percent: Int) {
        progressBar.progress = percent
        progressBar.visibility = if (percent in 1..99) View.VISIBLE else View.GONE
    }

    override fun onBlockedRequest() = runOnUiThread {
        blocked++
        blockedLabel.text = "$blocked rastreadores y anuncios bloqueados en esta sesión"
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (home.visibility == View.VISIBLE) super.onBackPressed() else if (!host.goBack()) showHome()
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!host.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (!host.onRequestPermissionsResult(requestCode)) super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle("browser", Bundle().apply { host.web.saveState(this) })
        super.onSaveInstanceState(outState)
    }

    override fun onPause() { host.onPause(); super.onPause() }
    override fun onResume() { super.onResume(); host.onResume() }
    override fun onDestroy() { host.destroy(); super.onDestroy() }

    private fun prefs() = getSharedPreferences("arion-browser", Context.MODE_PRIVATE)
    private fun bookmarks() = prefs().getStringSet("bookmarks", emptySet()).orEmpty()
    private fun history() = prefs().getString("history", "").orEmpty().split(RECORD_SEPARATOR).filter { SEPARATOR in it }
    private fun entry(title: String?, url: String) = "${title.orEmpty().replace(SEPARATOR, " ")}$SEPARATOR$url"
    private fun keyboard(show: Boolean) {
        val manager = getSystemService(InputMethodManager::class.java)
        if (show) manager.showSoftInput(address, InputMethodManager.SHOW_IMPLICIT)
        else manager.hideSoftInputFromWindow(address.windowToken, 0)
    }
    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }
    private fun iconButton(value: String, description: String, action: (View) -> Unit) = label(value, 24f, Color.WHITE).apply {
        gravity = Gravity.CENTER
        contentDescription = description
        setOnClickListener(action)
    }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun divider(parent: LinearLayout) {
        parent.addView(View(this).apply { setBackgroundColor(DIVIDER) }, LinearLayout.LayoutParams(MATCH, dp(1)))
    }
    private fun weighted() = LinearLayout.LayoutParams(0, MATCH, 1f)
    private fun margin(top: Int = 0, height: Int = ViewGroup.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(MATCH, height).apply { topMargin = dp(top) }
    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val SEPARATOR = "\u001f"
        const val RECORD_SEPARATOR = "\u001e"
        val BACKGROUND = Color.rgb(10, 9, 15)
        val SURFACE = Color.rgb(29, 29, 33)
        val OMNIBOX = Color.rgb(54, 61, 79)
        val CARD = Color.argb(220, 28, 27, 34)
        val MENU = Color.rgb(67, 66, 73)
        val ACCENT = Color.rgb(83, 91, 190)
        val MUTED = Color.rgb(174, 176, 187)
        val LIGHT_MUTED = Color.rgb(211, 211, 218)
        val DIVIDER = Color.rgb(88, 87, 94)
    }
}
