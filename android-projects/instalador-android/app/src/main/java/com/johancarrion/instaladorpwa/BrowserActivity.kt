package com.johancarrion.instaladorpwa

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.johancarrion.instaladorpwa.BrowserRecords.ListName
import com.johancarrion.core.ContentBlocker
import com.johancarrion.core.PageZoom
import com.johancarrion.core.WebHost
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

open class BrowserActivity : Activity(), WebHost.Listener {
    private lateinit var host: BrowserSurface
    private val siteZoom by lazy { SiteZoom(this) }
    private val prefs by lazy { BrowserPreferences(this) }
    private val renderer by lazy { prefs.renderer }
    private val usesGecko get() = renderer == BrowserRenderer.GECKO
    private val webExtensions by lazy { GeckoExtensions(this, browserSettings, ::newTab, ::openExtensionOptions) }
    private val browserSettings by lazy { BrowserSettings(this) }
    private val tabsPrefs by lazy { getSharedPreferences("browser-tabs", MODE_PRIVATE) }
    private val records by lazy { BrowserRecords(this) }
    private val privateBrowsing get() = this is IncognitoActivity
    private val privateZoom = mutableMapOf<String, Int>()
    private val profileName by lazy { if (privateBrowsing) "arion-private-${UUID.randomUUID()}" else null }
    private val tabs = mutableListOf(BrowserTab())
    private var selectedTab = 0
    private var desktopSite = false
    private var blockedRequests = 0
    private val protectionPreferences by lazy { getSharedPreferences("browser-protection", MODE_PRIVATE) }
    private var blockingEnabled = true
    private lateinit var address: EditText
    private lateinit var suggestions: LinearLayout
    private lateinit var tabsLabel: TextView
    private lateinit var installButton: Button
    private lateinit var protectionButton: ImageButton
    private lateinit var progressBar: ProgressBar
    private lateinit var page: FrameLayout
    private lateinit var home: BrowserHome
    private var currentUrl: String? = null
    private var showingHome = true
    private val recentPage by lazy { getSharedPreferences("browser-recent-page", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (privateBrowsing && !usesGecko && !WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            finish()
            return
        }
        val chrome = BrowserChrome.background
        window.statusBarColor = chrome
        window.navigationBarColor = chrome

        page = FrameLayout(this).apply { setBackgroundColor(chrome) }
        blockingEnabled = protectionPreferences.getBoolean("enabled", true)
        home = BrowserHome(this, privateBrowsing, ::openFromHome, ::showProtection) {
            prefs.recentQuickLinks = !prefs.recentQuickLinks
            updateHomeLinks()
        }
        home.showProtection(blockingEnabled, blockedRequests)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(chrome)
        }
        root.addView(toolbar())
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(BrowserChrome.accent)
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(2)))
        val viewport = FrameLayout(this).apply {
            addView(page, FrameLayout.LayoutParams(-1, -1))
            addView(home, FrameLayout.LayoutParams(-1, -1))
            suggestions = LinearLayout(this@BrowserActivity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(BrowserChrome.card)
                elevation = dp(8).toFloat()
                visibility = View.GONE
            }
            addView(suggestions, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        }
        root.addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottomBar())
        setContentView(root)
        bindAddressSuggestions()

        if (!privateBrowsing) restoreTabs(savedInstanceState ?: readSavedTabs())
        updateTabCount()
        createHost()
        val restored = !privateBrowsing && savedInstanceState?.getBundle("browser")?.let(host::restoreState) == true
        val tab = tabs[selectedTab]
        if (restored && savedInstanceState?.getBoolean("showingHome") == false) showPage()
        else if (!restored && tab.url != null && !tab.home) tab.url?.let(::navigate)
        else showHome()
        if (savedInstanceState == null) handleIncoming(intent, reuseCurrent = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent, reuseCurrent = false)
    }

    private fun handleIncoming(intent: Intent, reuseCurrent: Boolean) {
        val url = when (intent.action) {
            Intent.ACTION_SEND -> {
                val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(shared)?.value ?: shared
            }
            Intent.ACTION_VIEW -> intent.dataString?.takeIf(::isWebUrl)
            else -> null
        }?.takeIf { it.isNotBlank() } ?: return
        val existing = tabs.indexOfFirst { it.url == url && !it.home }
        when {
            url == currentUrl && !showingHome -> Unit
            existing >= 0 && existing != selectedTab -> switchTab(existing)
            (reuseCurrent && currentUrl == null) || tabs.size >= 12 -> navigate(url)
            else -> newTab(url)
        }
    }

    private fun searchHint(): String = if (privateBrowsing) {
        "${prefs.engine(true).label} · Incógnito"
    } else "Buscar con ${prefs.engine(false).label} o escribir URL"

    private fun toolbar(): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(7), dp(7), dp(7))

        address = EditText(this@BrowserActivity).apply {
            hint = searchHint()
            textSize = 16f
            setTextColor(BrowserChrome.text)
            setHintTextColor(BrowserChrome.secondary)
            background = BrowserChrome.shape(this@BrowserActivity, BrowserChrome.card, 16)
            setPadding(dp(16), 0, dp(12), 0)
            setSingleLine()
            setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, action, _ ->
                if (action != EditorInfo.IME_ACTION_GO) return@setOnEditorActionListener false
                navigate(text.toString())
                true
            }
        }
        addView(address, LinearLayout.LayoutParams(0, dp(48), 1f))

        protectionButton = chromeIcon(R.drawable.arion_ic_shield_done_filled, "Protección del sitio") {
            showSiteProtection()
        }
        addView(protectionButton, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) })

        installButton = toolbarButton("↓", "Instalar y crear acceso directo") {
            currentUrl?.let(::showInstallMenu)
        }.apply {
            textSize = 22f
            setTextColor(BrowserChrome.accent)
            background = BrowserChrome.button(this@BrowserActivity, BrowserChrome.card, 16)
            visibility = View.GONE
        }
        addView(installButton, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(6) })

    }

    private fun bindAddressSuggestions() {
        address.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun afterTextChanged(s: Editable?) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                showAddressSuggestions()
            }
        })
        address.setOnFocusChangeListener { _, _ -> showAddressSuggestions() }
    }

    private fun showAddressSuggestions() {
        suggestions.removeAllViews()
        val query = address.text.toString().trim()
        if (!address.hasFocus() || query.length < 2 || query == currentUrl) {
            suggestions.visibility = View.GONE
            return
        }
        if (!isWebUrl(query) && !Patterns.WEB_URL.matcher(query).matches()) {
            val engine = prefs.engine(privateBrowsing)
            suggestion("Buscar con ${engine.label}", query) { navigate(engine.search(query)) }
        }
        if (!privateBrowsing) {
            val saved = records.list(ListName.FAVORITES) + records.list(ListName.HISTORY)
            saved.asSequence().distinctBy { it.url }
                .filter { it.label.contains(query, ignoreCase = true) || it.url.contains(query, ignoreCase = true) }
                .take(4)
                .forEach { result -> suggestion(result.label, result.url) { navigate(result.url) } }
        }
        suggestions.visibility = if (suggestions.childCount == 0) View.GONE else View.VISIBLE
    }

    private fun suggestion(title: String, detail: String, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(7), dp(18), dp(7))
            minimumHeight = dp(52)
            isFocusable = true
            setOnClickListener { action() }
        }
        listOf(title, detail).forEachIndexed { index, value ->
            row.addView(TextView(this).apply {
                text = value
                textSize = if (index == 0) 15f else 12f
                setTextColor(if (index == 0) 0xFFF5F4FF.toInt() else 0xFFC1C5DA.toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        suggestions.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun chromeIcon(resource: Int, label: String, click: () -> Unit) = ImageButton(this).apply {
        setImageResource(resource)
        imageTintList = ColorStateList.valueOf(BrowserChrome.text)
        background = BrowserChrome.button(this@BrowserActivity, BrowserChrome.surface, 14)
        contentDescription = label
        setOnClickListener { click() }
    }

    private fun bottomBar() = LinearLayout(this).apply {
        setBackgroundColor(BrowserChrome.surface)
        gravity = Gravity.CENTER_VERTICAL
        fun action(mark: String, label: String, click: (View) -> Unit) {
            val control = TextView(this@BrowserActivity).apply {
                text = mark
                textSize = 23f
                setTextColor(BrowserChrome.text)
                background = BrowserChrome.button(this@BrowserActivity, BrowserChrome.surface, 16)
                gravity = Gravity.CENTER
                contentDescription = label
                isFocusable = true
                setOnClickListener { click(this) }
            }
            if (label == "Pestañas") tabsLabel = control
            addView(control, LinearLayout.LayoutParams(0, dp(56), 1f))
        }
        action("⌂", "Inicio") { showHome() }
        if (!privateBrowsing) addView(chromeIcon(R.drawable.arion_ic_bookmark_menu_view, "Favoritos") {
            showRecords(ListName.FAVORITES, "Favoritos")
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        addView(chromeIcon(R.drawable.arion_ic_search_21dp, "Buscar") {
            address.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(address, InputMethodManager.SHOW_IMPLICIT)
        }, LinearLayout.LayoutParams(0, dp(56), 1f))
        action("1", "Pestañas") { showTabs() }
        addView(chromeIcon(R.drawable.arion_ic_menu, "Más opciones", ::showMenu), LinearLayout.LayoutParams(0, dp(56), 1f))
    }

    private fun updateTabCount() {
        tabsLabel.text = tabs.size.toString()
        tabsLabel.contentDescription = "Pestañas abiertas: ${tabs.size}"
    }

    private fun toolbarButton(label: String, description: String, action: () -> Unit) =
        Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = label
            contentDescription = description
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener { action() }
        }

    private fun showMenu() {
        val entries = mutableListOf<BrowserSettings.Entry>()
        fun entry(section: String, label: String, mark: String, action: () -> Unit) {
            entries += BrowserSettings.Entry(section, label, mark = mark, action = action)
        }
        val url = currentUrl?.takeUnless { showingHome }

        if (!privateBrowsing && url != null) {
            entries += BrowserSettings.Entry(
                "Sitio actual", "Instalar y crear acceso directo", "Instala esta web como app o fíjala en Inicio", mark = "↓"
            ) { showInstallMenu(url) }
        }
        entry("Navegación", "Nueva pestaña", "+") { newTab() }
        if (!privateBrowsing) entry("Navegación", "Nueva pestaña de incógnito", "◉") { openIncognito() }
        entry("Navegación", "Pestañas y grupos", "▢") { showTabs() }
        if (!privateBrowsing) {
            entry("Biblioteca", "Historial", "◷") { showRecords(ListName.HISTORY, "Historial") }
            entry("Biblioteca", "Favoritos", "☆") { showRecords(ListName.FAVORITES, "Favoritos") }
            entry("Biblioteca", "Pestañas recientes", "▣") { showRecords(ListName.CLOSED, "Pestañas recientes") }
        }
        entry("Biblioteca", "Descargas", "⇩") { openDownloads() }
        if (url != null) {
            entry("Página", "Zoom · ${zoomLevel(url)} %", "⊕") { showZoom(url) }
            entry("Página", "Buscar en la página", "⌕") { showFindInPage() }
            entry("Página", "Traducir al español", "A") { translatePage(url) }
            entry("Página", "Modo de lectura", "≡") { showReader() }
            if (!privateBrowsing) {
                val favorite = records.list(ListName.FAVORITES).any { it.url == url }
                entry("Página", if (favorite) "Quitar de favoritos" else "Añadir a favoritos", "☆") {
                    toggleFavorite(url, favorite)
                }
            }
            entries += BrowserSettings.Entry("Página", "Sitio para computadoras", checked = desktopSite) {
                desktopSite = !desktopSite
                host.setDesktopSite(desktopSite)
                host.reload()
            }
            if (!privateBrowsing || !usesGecko) {
                entry("Página", "Borrar almacenamiento del sitio", "×") { confirmClearSite(url) }
            }
            entry("Página", "Abrir en otro navegador", "↗") { openInSystemBrowser(url) }
        }
        entry("Arion", "Configuración", "⚙") { showSettings() }
        entry("Arion", "Extensiones", "◇") { showExtensions() }
        entry("Arion", "Asistente MiMo", "✧") { newTab("https://mimo.mi.com/studio/#/c") }

        val shortcuts = if (url == null) emptyList() else listOf(
            BrowserSettings.Entry("", "Atrás", mark = "←", enabled = host.canGoBack) { host.goBack() },
            BrowserSettings.Entry("", "Adelante", mark = "→", enabled = host.canGoForward) { host.goForward() },
            BrowserSettings.Entry("", "Compartir página", mark = "↗") { sharePage(url) },
            BrowserSettings.Entry("", "Recargar", mark = "↻") { host.reload() }
        )
        browserSettings.show("Menú de Arion", entries, shortcuts = shortcuts, expanded = true, subtitle = url?.let { Uri.parse(it).host })
    }

    private fun showInstallMenu(url: String) {
        if (privateBrowsing || !isWebUrl(url)) return
        browserSettings.show(
            "Instalar y crear acceso directo",
            listOf(
                BrowserSettings.Entry("", "Instalar app", "Genera un APK con nombre e icono propios", mark = "↓") {
                    openInstaller(url, MainActivity.ACTION_INSTALL)
                },
                BrowserSettings.Entry("", "Crear acceso directo", "Fija la web en Inicio con la sesión de Arion", mark = "↗") {
                    openInstaller(url, MainActivity.ACTION_SHORTCUT)
                }
            ),
            subtitle = Uri.parse(url).host
        )
    }

    private fun createHost() {
        val rules = getSharedPreferences("content-filters", MODE_PRIVATE).getStringSet("rules", emptySet()).orEmpty()
        host = if (usesGecko) {
            GeckoSurface(this, page, this, privateBrowsing)
        } else {
            val blocker = if (privateBrowsing) null else ContentBlocker(rules.toSet())
            WebViewSurface(this, page, this, blocker, profileName).apply {
                configurePinchZoom({ currentUrl }, ::zoomLevel, ::saveZoom)
            }
        }
        applySiteProtection(currentUrl?.takeUnless { showingHome })
        applyBrowserOptions()
        host.setDesktopSite(desktopSite)
    }

    private fun zoomLevel(url: String): Int =
        if (privateBrowsing) PageZoom.siteHost(url)?.let { privateZoom[it] } ?: PageZoom.DEFAULT else siteZoom.level(url)

    private fun saveZoom(url: String, level: Int) {
        if (privateBrowsing) PageZoom.siteHost(url)?.let { privateZoom[it] = level }
        else siteZoom.save(url, level)
    }

    private fun showTabs() {
        val entries = tabs.mapIndexed { index, tab ->
            val url = if (index == selectedTab) currentUrl else tab.url
            val title = if (index == selectedTab) host.title else tab.title
            val name = title?.takeIf { !url.isNullOrEmpty() && it.isNotBlank() } ?: url ?: "Nueva pestaña"
            val domain = url?.let { Uri.parse(it).host }.orEmpty()
            BrowserSettings.Entry(tab.group ?: "Sin grupo", name, domain, selected = index == selectedTab) {
                switchTab(index)
            }
        }
        browserSettings.show(
            if (privateBrowsing) "Pestañas de incógnito" else "Pestañas",
            entries,
            shortcuts = listOf(
                BrowserSettings.Entry("", "Nueva pestaña", mark = "+") { newTab() },
                BrowserSettings.Entry("", "Agrupar pestaña", mark = "▣") { showTabGroups() },
                BrowserSettings.Entry("", "Cerrar pestaña actual", mark = "×") { closeCurrentTab() }
            ),
            subtitle = "${tabs.size} de 12 abiertas",
            expanded = true
        )
    }

    private fun showTabGroups() {
        val groups = tabs.mapNotNull { it.group }.distinct()
        val items = groups + listOf("Nuevo grupo", "Quitar del grupo")
        AlertDialog.Builder(this)
            .setTitle("Agrupar pestaña")
            .setItems(items.toTypedArray()) { _, index ->
                val tab = tabs[selectedTab]
                when {
                    index < groups.size -> tab.group = groups[index]
                    index == groups.size -> {
                        val name = EditText(this).apply { hint = "Nombre del grupo"; setSingleLine() }
                        AlertDialog.Builder(this).setTitle("Nuevo grupo").setView(name)
                            .setPositiveButton("Guardar") { _, _ ->
                                name.text.toString().trim().take(48).takeIf { it.isNotEmpty() }?.let { tab.group = it }
                            }
                            .setNegativeButton("Cancelar", null).show()
                    }
                    else -> tab.group = null
                }
            }
            .setNegativeButton("Cerrar", null).show()
    }

    private fun newTab(url: String? = null) {
        if (tabs.size >= 12) {
            Toast.makeText(this, "Ya tienes 12 pestañas abiertas", Toast.LENGTH_SHORT).show()
            return
        }
        saveActiveTab()
        tabs.add(BrowserTab())
        activateTab(tabs.lastIndex)
        if (url != null) navigate(url)
        else {
            address.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(address, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun switchTab(index: Int) {
        if (index == selectedTab) return
        saveActiveTab()
        activateTab(index)
    }

    private fun closeCurrentTab() {
        if (!privateBrowsing) currentUrl?.let {
            records.remember(ListName.CLOSED, BrowserRecords.Page(it, host.title.orEmpty()))
        }
        tabs.removeAt(selectedTab)
        if (tabs.isEmpty()) tabs.add(BrowserTab())
        activateTab(selectedTab.coerceAtMost(tabs.lastIndex))
    }

    private fun saveActiveTab() {
        val tab = tabs[selectedTab]
        tab.url = currentUrl
        tab.title = host.title
        tab.home = showingHome
        tab.desktop = desktopSite
        tab.history = Bundle().apply { host.saveState(this) }
    }

    private fun activateTab(index: Int) {
        host.destroy()
        selectedTab = index
        updateTabCount()
        val tab = tabs[index]
        currentUrl = tab.url
        desktopSite = tab.desktop
        progressBar.visibility = View.GONE
        createHost()
        val restored = tab.history?.let(host::restoreState) == true
        tab.history = null
        if (tab.home) showHome(remember = false)
        else if (restored) showPage()
        else if (tab.url != null) tab.url?.let(::navigate)
        else showHome(remember = false)
    }

    private fun restoreTabs(state: Bundle?) {
        if (state == null) return
        @Suppress("DEPRECATION")
        val saved = state.getParcelableArrayList<Bundle>("tabs") ?: return
        if (saved.isEmpty()) return
        tabs.clear()
        saved.forEach { tab ->
            tabs.add(BrowserTab(
                url = tab.getString("url"),
                title = tab.getString("title"),
                home = tab.getBoolean("home", true),
                desktop = tab.getBoolean("desktop"),
                group = tab.getString("group")
            ))
        }
        selectedTab = state.getInt("selectedTab").coerceIn(tabs.indices)
        currentUrl = tabs[selectedTab].url
        desktopSite = tabs[selectedTab].desktop
    }

    private fun openIncognito() {
        if (usesGecko || WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            startActivity(Intent(this, IncognitoActivity::class.java))
        } else {
            Toast.makeText(this, "Actualiza Android System WebView para abrir incógnito", Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleFavorite(url: String, saved: Boolean) {
        if (saved) records.remove(ListName.FAVORITES, url)
        else records.remember(ListName.FAVORITES, BrowserRecords.Page(url, host.title.orEmpty()))
        Toast.makeText(this, if (saved) "Favorito eliminado" else "Guardado en favoritos", Toast.LENGTH_SHORT).show()
    }

    private fun showRecords(list: ListName, label: String) {
        val pages = records.list(list)
        val builder = AlertDialog.Builder(this).setTitle(label).setPositiveButton("Cerrar", null)
        if (pages.isEmpty()) builder.setMessage("Todavía está vacío.")
        else builder.setItems(pages.map { it.label }.toTypedArray()) { _, index ->
            if (list == ListName.CLOSED) newTab(pages[index].url) else navigate(pages[index].url)
        }
        if (list == ListName.HISTORY && pages.isNotEmpty()) {
            builder.setNeutralButton("Borrar historial") { _, _ ->
                AlertDialog.Builder(this).setMessage("¿Borrar el historial de Arion?")
                    .setPositiveButton("Borrar") { _, _ ->
                        records.clear(ListName.HISTORY)
                        recentPage.edit().clear().apply()
                        home.showRecent(null, null)
                        updateHomeLinks()
                    }
                    .setNegativeButton("Cancelar", null).show()
            }
        }
        builder.show()
    }

    private fun openDownloads() {
        runCatching { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
            .onFailure { Toast.makeText(this, "Descargas no está disponible", Toast.LENGTH_SHORT).show() }
    }

    private fun translatePage(url: String) {
        val translation = Uri.parse("https://translate.google.com/translate").buildUpon()
            .appendQueryParameter("sl", "auto")
            .appendQueryParameter("tl", "es")
            .appendQueryParameter("u", url)
            .build()
        newTab(translation.toString())
    }

    private fun showReader() {
        val document = host
        document.readText { result ->
            if (isFinishing || isDestroyed || document !== host) return@readText
            val text = result.orEmpty().trim()
            if (text.isBlank()) {
                Toast.makeText(this, "Esta página no tiene texto disponible", Toast.LENGTH_SHORT).show()
                return@readText
            }
            val content = TextView(this).apply {
                this.text = text
                textSize = 18f
                setTextIsSelectable(true)
                setPadding(dp(22), dp(12), dp(22), dp(20))
            }
            AlertDialog.Builder(this).setTitle("Modo de lectura")
                .setView(ScrollView(this).apply { addView(content) })
                .setPositiveButton("Cerrar", null).show()
        }
    }

    private fun confirmClearSite(url: String) {
        AlertDialog.Builder(this).setTitle("Borrar almacenamiento del sitio")
            .setMessage("Se vaciará el almacenamiento de esta página en Arion.")
            .setPositiveButton("Borrar") { _, _ ->
                if (currentUrl != url) return@setPositiveButton
                host.clearSite(url) { cleared ->
                    if (cleared) host.reload()
                    Toast.makeText(this, if (cleared) "Almacenamiento borrado" else "No se pudo borrar", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun sharePage(url: String) {
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(share, "Compartir página"))
    }

    private fun showSiteProtection() {
        val siteUrl = currentUrl?.takeUnless { showingHome } ?: return showProtection()
        val site = PageZoom.siteHost(siteUrl) ?: return showProtection()
        val enabled = blockingEnabled && !prefs.siteBlockingPaused(site, privateBrowsing)
        val engineDescription = if (usesGecko) "Bloqueo de rastreadores de GeckoView"
            else "Bloqueo de anuncios y rastreadores de Arion"
        browserSettings.show("Protección del sitio", listOf(
            BrowserSettings.Entry("", "Bloqueo en este sitio", engineDescription, checked = enabled) {
                if (!blockingEnabled) {
                    blockingEnabled = true
                    protectionPreferences.edit().putBoolean("enabled", true).apply()
                }
                prefs.setSiteBlockingPaused(site, enabled, privateBrowsing)
                applySiteProtection(siteUrl)
                host.reload()
                showSiteProtection()
            },
            BrowserSettings.Entry("", "Protección general", "$blockedRequests solicitudes bloqueadas") { showProtection() }
        ), subtitle = site)
    }

    private fun applySiteProtection(url: String?) {
        val site = url?.let(PageZoom::siteHost)
        val enabled = blockingEnabled && (site == null || !prefs.siteBlockingPaused(site, privateBrowsing))
        if (host.blockingEnabled != enabled) host.blockingEnabled = enabled
        protectionButton.imageTintList = ColorStateList.valueOf(
            if (enabled) BrowserChrome.accent else BrowserChrome.secondary
        )
    }

    private fun showProtection() {
        val label = if (blockingEnabled) "Pausar bloqueo" else "Activar bloqueo"
        AlertDialog.Builder(this).setTitle("Protección de Arion")
            .setMessage("$blockedRequests solicitudes de anuncios y rastreadores bloqueadas desde que abriste Arion.")
            .setPositiveButton(label) { _, _ ->
                blockingEnabled = !blockingEnabled
                protectionPreferences.edit().putBoolean("enabled", blockingEnabled).apply()
                applySiteProtection(currentUrl?.takeUnless { showingHome })
                home.showProtection(blockingEnabled, blockedRequests)
                if (!showingHome && currentUrl != null) host.reload()
            }
            .apply {
                if (usesGecko && !privateBrowsing) setNeutralButton("Extensiones") { _, _ -> webExtensions.show() }
                else if (!privateBrowsing) setNeutralButton("Listas") { _, _ -> openInstaller(null) }
            }
            .setNegativeButton("Cerrar", null).show()
    }

    override fun onBlockedRequest() {
        runOnUiThread {
            if (!isDestroyed) {
                blockedRequests++
                home.showProtection(blockingEnabled, blockedRequests)
            }
        }
    }

    private fun applyBrowserOptions() {
        host.setPageOptions(prefs.darkPages, prefs.blockPopups, !privateBrowsing && prefs.thirdPartyCookies)
    }

    private fun showSettings() {
        val entries = mutableListOf(
            BrowserSettings.Entry("Búsqueda", "Motor de búsqueda", prefs.engine(false).label) { chooseEngine(false) },
            BrowserSettings.Entry("Búsqueda", "Motor para incógnito", prefs.engine(true).label) { chooseEngine(true) },
            BrowserSettings.Entry("Navegación", "Pestañas y grupos", "${tabs.size} pestañas abiertas") { showTabs() },
            BrowserSettings.Entry("Navegación", "Descargas", "Abrir el gestor de Android") { openDownloads() },
            BrowserSettings.Entry("Navegación", "Navegador predeterminado", "Gestionar en Android") { setDefaultBrowser() },
            BrowserSettings.Entry("Privacidad y sitios", "Permisos de Arion", "Cámara, micrófono y otros permisos del sistema") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            },
            BrowserSettings.Entry("Herramientas", "Extensiones", "Filtros, ventanas emergentes, modo oscuro y lectura") { showExtensions() }
        )
        if (!privateBrowsing) {
            entries += BrowserSettings.Entry("Navegación", "Motor de navegación", renderer.label) { chooseRenderer() }
            entries += BrowserSettings.Entry("Privacidad y sitios", "Cookies de terceros",
                "Algunos sitios las necesitan para iniciar sesión", checked = prefs.thirdPartyCookies) {
                prefs.thirdPartyCookies = !prefs.thirdPartyCookies
                reloadWithOptions()
                showSettings()
            }
            entries += BrowserSettings.Entry("Apps web", "Instalador y accesos directos",
                "Instala webs con sesión compartida o aislada") { openInstaller(null) }
        }
        browserSettings.show("Configuración", entries, searchable = true)
    }

    private fun chooseRenderer() {
        browserSettings.show("Motor de navegación", BrowserRenderer.entries.map { option ->
            val detail = if (option == BrowserRenderer.GECKO) "Motor de Firefox con WebExtensions"
                else "Perfil original de Arion y sus sesiones"
            BrowserSettings.Entry("", option.label, detail, selected = option == renderer) {
                if (option == renderer) return@Entry
                prefs.renderer = option
                recreate()
            }
        }, subtitle = "Cada motor mantiene sus propias sesiones.")
    }

    private fun chooseEngine(privateMode: Boolean) {
        val selected = prefs.engine(privateMode)
        browserSettings.show(
            if (privateMode) "Motor para incógnito" else "Motor de búsqueda",
            SearchEngine.entries.map { engine ->
                BrowserSettings.Entry("", engine.label, mark = engine.label.take(1), selected = engine == selected) {
                    prefs.setEngine(privateMode, engine)
                    address.hint = searchHint()
                    showSettings()
                }
            }
        )
    }

    private fun showExtensions() {
        val darkSupported = usesGecko || WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)
        val hasPage = !showingHome && currentUrl != null
        val items = mutableListOf(
            BrowserSettings.Entry("Privacidad", "Bloquear ventanas emergentes",
                "Permite las ventanas que se abren al tocar un enlace", checked = prefs.blockPopups) {
                prefs.blockPopups = !prefs.blockPopups
                applyBrowserOptions()
                showExtensions()
            },
            BrowserSettings.Entry("Página", "Páginas oscuras",
                if (darkSupported) "Adapta las páginas claras al tema oscuro del dispositivo" else "Requiere actualizar Android System WebView",
                enabled = darkSupported, checked = prefs.darkPages) {
                prefs.darkPages = !prefs.darkPages
                reloadWithOptions()
                showExtensions()
            },
            BrowserSettings.Entry("Página", "Modo de lectura",
                if (hasPage) "Extrae el texto de la página actual" else "Abre una página para usar esta herramienta",
                enabled = hasPage) { showReader() },
            BrowserSettings.Entry("Página", "Traducir al español",
                if (hasPage) "Abre la página con Google Translate" else "Abre una página para usar esta herramienta",
                enabled = hasPage) { currentUrl?.let(::translatePage) }
        )
        if (!privateBrowsing) {
            items.add(0, BrowserSettings.Entry("Privacidad", "Bloqueo de anuncios y rastreadores",
                "Contador y control de protección", checked = blockingEnabled) { showProtection() })
            if (!usesGecko) items.add(1, BrowserSettings.Entry("Privacidad", "Listas de bloqueo",
                "Importa reglas y administra excepciones") { openInstaller(null) })
        }
        if (!privateBrowsing && usesGecko) {
            items.add(0, BrowserSettings.Entry("WebExtensions", "Gestionar extensiones de Firefox",
                "Instalar, activar, desactivar o quitar extensiones firmadas") { webExtensions.show() })
        }
        browserSettings.show("Extensiones", items)
    }

    private fun reloadWithOptions() {
        applyBrowserOptions()
        if (!showingHome) host.reload()
    }

    private fun openExtensionOptions(url: String) {
        if (!usesGecko || Uri.parse(url).scheme != "moz-extension") return
        if (tabs.size < 12) {
            saveActiveTab()
            tabs.add(BrowserTab())
            activateTab(tabs.lastIndex)
        }
        currentUrl = null
        showPage()
        host.load(url)
    }

    private fun openInSystemBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        val chooser = Intent.createChooser(intent, "Abrir en otro navegador").apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this@BrowserActivity, BrowserActivity::class.java)))
        }
        startActivity(chooser)
    }

    private fun setDefaultBrowser() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                Toast.makeText(this, "Arion ya es el navegador predeterminado", Toast.LENGTH_SHORT).show()
                return
            }
            if (roles.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                @Suppress("DEPRECATION")
                startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 7120)
                return
            }
        }
        startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }

    private fun showZoom(url: String) {
        val selected = zoomLevel(url)
        val levels = (listOf(50, 67, 80, 90, 100, 110, 125, 150, 175, 200) + selected).distinct().sorted()
        val labels = levels.map { "$it %" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Zoom de página")
            .setSingleChoiceItems(labels, levels.indexOf(selected)) { dialog, index ->
                val percent = levels[index]
                saveZoom(url, percent)
                host.zoom(url, percent)
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showFindInPage() {
        val input = EditText(this).apply {
            hint = "Texto que buscas"
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        var lastQuery = ""
        fun find(forward: Boolean) {
            val query = input.text.toString().trim()
            if (query.isEmpty()) return
            if (query == lastQuery) host.find(null, forward) else {
                lastQuery = query
                host.find(query, forward)
            }
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
        }
        input.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            find(true)
            true
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Buscar en la página")
            .setView(input)
            .setNeutralButton("Anterior", null)
            .setPositiveButton("Siguiente", null)
            .setNegativeButton("Cerrar", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener { find(false) }
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { find(true) }
        }
        dialog.setOnDismissListener { host.clearMatches() }
        dialog.show()
    }

    private fun navigate(input: String) {
        val query = input.trim()
        if (query.isEmpty()) return
        val url = when {
            isWebUrl(query) -> Uri.parse(query).normalizeScheme().toString()
            !query.any(Char::isWhitespace) && Patterns.WEB_URL.matcher(query).matches() &&
                !query.contains("://") -> "https://$query"
            else -> prefs.engine(privateBrowsing).search(query)
        }
        currentUrl = url
        showPage()
        host.load(url)
    }

    private fun openFromHome(url: String) {
        if (currentUrl == url && host.url == url) showPage() else navigate(url)
    }

    private fun showPage() {
        showingHome = false
        applySiteProtection(currentUrl)
        home.visibility = View.GONE
        page.visibility = View.VISIBLE
        installButton.visibility = if (privateBrowsing) View.GONE else View.VISIBLE
        installButton.isEnabled = currentUrl != null
        address.setText(currentUrl)
        hideKeyboard()
        host.view.requestFocus()
    }

    private fun showHome(remember: Boolean = true) {
        if (remember && !showingHome) host.url?.let(::rememberPage)
        showingHome = true
        applySiteProtection(null)
        hideKeyboard()
        page.visibility = View.GONE
        home.visibility = View.VISIBLE
        installButton.visibility = View.GONE
        progressBar.visibility = View.GONE
        address.setText("")
        if (!privateBrowsing) {
            home.showRecent(recentPage.getString("url", null), recentPage.getString("title", null))
            updateHomeLinks()
        }
        home.requestFocus()
    }

    private fun updateHomeLinks() {
        if (privateBrowsing) return
        val recent = prefs.recentQuickLinks
        home.showQuickLinks(records.list(if (recent) ListName.HISTORY else ListName.FAVORITES), recent)
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
    }

    private fun isWebUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        return (uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null && url.none(Char::isWhitespace)
    }

    private fun openInstaller(url: String?, mode: String = Intent.ACTION_SEND) {
        startActivity(Intent(this, MainActivity::class.java).apply {
            if (url != null) {
                action = mode
                putExtra(Intent.EXTRA_TEXT, url)
                putExtra(PageZoom.EXTRA, siteZoom.level(url))
            }
        })
    }

    override fun onUrl(url: String) {
        if (!isWebUrl(url)) return
        currentUrl = url
        applySiteProtection(url)
        if (!showingHome && !address.hasFocus()) address.setText(url)
        installButton.isEnabled = true
    }

    override fun onPageFinished(url: String) {
        host.zoom(url, zoomLevel(url))
        rememberPage(url)
    }

    private fun rememberPage(url: String) {
        if (privateBrowsing || !isWebUrl(url)) return
        val title = host.title?.trim()?.take(160)
        records.remember(ListName.HISTORY, BrowserRecords.Page(url, title.orEmpty()))
        recentPage.edit().putString("url", url).putString("title", title).apply()
        if (showingHome) {
            home.showRecent(url, title)
            updateHomeLinks()
        }
    }

    override fun onProgress(percent: Int) {
        progressBar.progress = percent
        progressBar.visibility = if (!showingHome && percent in 1..99) View.VISIBLE else View.GONE
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (suggestions.visibility == View.VISIBLE) {
            hideKeyboard()
            address.clearFocus()
            return
        }
        if (showingHome) super.onBackPressed()
        else if (!host.goBack()) showHome()
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!host.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (!host.onRequestPermissionsResult(requestCode)) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    private fun saveTabsToDisk() {
        saveActiveTab()
        val saved = JSONArray()
        tabs.forEach { tab ->
            saved.put(JSONObject().put("url", tab.url).put("title", tab.title)
                .put("home", tab.home).put("desktop", tab.desktop).put("group", tab.group))
        }
        tabsPrefs.edit().putString("tabs", saved.toString()).putInt("selected", selectedTab).apply()
    }

    private fun readSavedTabs(): Bundle? {
        val encoded = tabsPrefs.getString("tabs", null) ?: return null
        return runCatching {
            val saved = JSONArray(encoded)
            val restored = ArrayList<Bundle>()
            for (index in 0 until minOf(saved.length(), 12)) {
                val tab = saved.getJSONObject(index)
                restored.add(Bundle().apply {
                    putString("url", tab.optString("url").takeIf { isWebUrl(it) })
                    putString("title", tab.optString("title"))
                    putBoolean("home", tab.optBoolean("home", true))
                    putBoolean("desktop", tab.optBoolean("desktop"))
                    putString("group", tab.optString("group").takeIf { it.isNotBlank() })
                })
            }
            Bundle().apply {
                putParcelableArrayList("tabs", restored)
                putInt("selectedTab", tabsPrefs.getInt("selected", 0))
            }
        }.getOrNull()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (!privateBrowsing) {
            saveActiveTab()
            outState.putBoolean("showingHome", showingHome)
            outState.putBundle("browser", tabs[selectedTab].history)
            outState.putInt("selectedTab", selectedTab)
            outState.putParcelableArrayList("tabs", ArrayList(tabs.map { tab ->
                Bundle().apply {
                    putString("url", tab.url)
                    putString("title", tab.title)
                    putBoolean("home", tab.home)
                    putBoolean("desktop", tab.desktop)
                    putString("group", tab.group)
                }
            }))
        }
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        if (::host.isInitialized) {
            if (!showingHome) host.url?.let(::rememberPage)
            if (!privateBrowsing) saveTabsToDisk()
            host.onPause()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::host.isInitialized) {
            address.hint = searchHint()
            applyBrowserOptions()
            host.onResume()
        }
    }

    override fun onDestroy() {
        if (::host.isInitialized) {
            host.destroy()
            if (!usesGecko) profileName?.let { runCatching { ProfileStore.getInstance().deleteProfile(it) } }
        }
        super.onDestroy()
    }

    private data class BrowserTab(
        var url: String? = null,
        var title: String? = null,
        var home: Boolean = true,
        var desktop: Boolean = false,
        var group: String? = null,
        var history: Bundle? = null
    )

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
