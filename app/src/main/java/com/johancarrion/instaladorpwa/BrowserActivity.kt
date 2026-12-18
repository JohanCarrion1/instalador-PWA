package com.johancarrion.instaladorpwa

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import com.johancarrion.core.WebHost

class BrowserActivity : Activity(), WebHost.Listener {
    private lateinit var host: WebHost
    private lateinit var address: EditText
    private lateinit var homeButton: Button
    private lateinit var installButton: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var page: FrameLayout
    private lateinit var home: BrowserHome
    private var currentUrl: String? = null
    private var showingHome = true
    private val recentPage by lazy { getSharedPreferences("browser-recent-page", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val chrome = Color.rgb(11, 14, 29)
        window.statusBarColor = chrome
        window.navigationBarColor = chrome

        page = FrameLayout(this).apply { setBackgroundColor(chrome) }
        home = BrowserHome(this, ::openFromHome)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(chrome)
        }
        root.addView(toolbar())
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        root.addView(progressBar, LinearLayout.LayoutParams(-1, dp(2)))
        val viewport = FrameLayout(this).apply {
            addView(page, FrameLayout.LayoutParams(-1, -1))
            addView(home, FrameLayout.LayoutParams(-1, -1))
        }
        root.addView(viewport, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        host = WebHost(this, page, this)
        host.web.setBackgroundColor(chrome)
        host.web.settings.useWideViewPort = true

        val restored = savedInstanceState?.getBundle("browser")?.let { host.web.restoreState(it) }
        if (restored != null) restored.currentItem?.url?.let(::onUrl)
        if (restored != null && savedInstanceState?.getBoolean("showingHome") == false) {
            showPage()
        } else {
            showHome()
        }
        if (restored == null && intent.action == Intent.ACTION_SEND) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val url = Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(shared)?.value ?: shared
            navigate(url)
        }
    }

    private fun toolbar(): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(7), dp(7), dp(7))

        homeButton = toolbarButton("⌂", "Inicio") { showHome() }.apply {
            textSize = 25f
            visibility = View.GONE
        }
        addView(homeButton, LinearLayout.LayoutParams(dp(38), dp(48)))

        address = EditText(this@BrowserActivity).apply {
            hint = "Buscar o escribir dirección"
            textSize = 16f
            setTextColor(0xFFF5F4FF.toInt())
            setHintTextColor(0xFFBBBBD4.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(0xFF1D223D.toInt())
            }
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

        installButton = toolbarButton("Instalar", "Instalar el sitio actual") { openInstaller(currentUrl) }
            .apply {
                setTextColor(0xFFD0C3FF.toInt())
                visibility = View.GONE
            }
        addView(installButton, LinearLayout.LayoutParams(-2, dp(48)))

        val menuButton = toolbarButton("⋮", "Más opciones") {}
        menuButton.setOnClickListener { showMenu(menuButton) }
        addView(menuButton, LinearLayout.LayoutParams(dp(44), dp(48)))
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

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            if (!showingHome) {
                menu.add("Atrás").apply {
                    isEnabled = host.web.canGoBack()
                    setOnMenuItemClickListener { host.goBack(); true }
                }
                menu.add("Adelante").apply {
                    isEnabled = host.web.canGoForward()
                    setOnMenuItemClickListener { host.web.goForward(); true }
                }
                menu.add("Recargar").apply {
                    isEnabled = currentUrl != null
                    setOnMenuItemClickListener { host.reload(); true }
                }
            }
            menu.add("Accesos directos y listas").setOnMenuItemClickListener {
                openInstaller(null)
                true
            }
            show()
        }
    }

    private fun navigate(input: String) {
        val query = input.trim()
        if (query.isEmpty()) return
        val url = when {
            isWebUrl(query) -> Uri.parse(query).normalizeScheme().toString()
            !query.any(Char::isWhitespace) && Patterns.WEB_URL.matcher(query).matches() &&
                !query.contains("://") -> "https://$query"
            else -> Uri.parse("https://duckduckgo.com/").buildUpon().appendQueryParameter("q", query).build().toString()
        }
        currentUrl = url
        showPage()
        host.load(url)
    }

    private fun openFromHome(url: String) {
        if (currentUrl == url && host.web.url == url) showPage() else navigate(url)
    }

    private fun showPage() {
        showingHome = false
        home.visibility = View.GONE
        page.visibility = View.VISIBLE
        homeButton.visibility = View.VISIBLE
        installButton.visibility = View.VISIBLE
        installButton.isEnabled = currentUrl != null
        address.setText(currentUrl)
        hideKeyboard()
        host.web.requestFocus()
    }

    private fun showHome() {
        if (!showingHome) host.web.url?.let(::rememberPage)
        showingHome = true
        hideKeyboard()
        page.visibility = View.GONE
        home.visibility = View.VISIBLE
        homeButton.visibility = View.GONE
        installButton.visibility = View.GONE
        progressBar.visibility = View.GONE
        address.setText("")
        home.showRecent(recentPage.getString("url", null), recentPage.getString("title", null))
        home.requestFocus()
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
    }

    private fun isWebUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        return (uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null && url.none(Char::isWhitespace)
    }

    private fun openInstaller(url: String?) {
        startActivity(Intent(this, MainActivity::class.java).apply {
            if (url != null) {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, url)
            }
        })
    }

    override fun onUrl(url: String) {
        if (!isWebUrl(url)) return
        currentUrl = url
        if (!showingHome && !address.hasFocus()) address.setText(url)
        installButton.isEnabled = true
    }

    override fun onPageFinished(url: String) {
        rememberPage(url)
    }

    private fun rememberPage(url: String) {
        if (!isWebUrl(url)) return
        val title = host.web.title?.trim()?.take(160)
        recentPage.edit().putString("url", url).putString("title", title).apply()
        if (showingHome) home.showRecent(url, title)
    }

    override fun onProgress(percent: Int) {
        progressBar.progress = percent
        progressBar.visibility = if (!showingHome && percent in 1..99) View.VISIBLE else View.GONE
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (showingHome) super.onBackPressed()
        else if (!host.goBack()) showHome()
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!host.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("showingHome", showingHome)
        outState.putBundle("browser", Bundle().apply { host.web.saveState(this) })
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        if (!showingHome) host.web.url?.let(::rememberPage)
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

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
