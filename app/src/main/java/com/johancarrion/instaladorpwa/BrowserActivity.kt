package com.johancarrion.instaladorpwa

import android.app.Activity
import android.content.Intent
import android.graphics.Color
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
    private lateinit var backButton: Button
    private lateinit var installButton: Button
    private lateinit var progressBar: ProgressBar
    private var currentUrl: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val chrome = Color.rgb(17, 19, 31)
        window.statusBarColor = chrome
        window.navigationBarColor = chrome

        val page = FrameLayout(this).apply { setBackgroundColor(chrome) }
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
        root.addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        host = WebHost(this, page, this)
        host.web.setBackgroundColor(chrome)
        host.web.settings.useWideViewPort = true

        val restored = savedInstanceState?.getBundle("browser")?.let { host.web.restoreState(it) }
        if (restored != null) {
            restored.currentItem?.url?.let(::onUrl)
        } else if (intent.action == Intent.ACTION_SEND) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val url = Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(shared)?.value ?: shared
            navigate(url)
        }
        host.web.requestFocus()
    }

    private fun toolbar(): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(4), dp(4), dp(4))

        backButton = toolbarButton("‹", "Atrás") { host.goBack() }.apply { isEnabled = false }
        addView(backButton, LinearLayout.LayoutParams(dp(44), dp(48)))

        address = EditText(this@BrowserActivity).apply {
            hint = "Buscar o escribir dirección"
            textSize = 15f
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
            .apply { isEnabled = false }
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
            menu.add("Adelante").apply {
                isEnabled = host.web.canGoForward()
                setOnMenuItemClickListener { host.web.goForward(); true }
            }
            menu.add("Recargar").apply {
                isEnabled = currentUrl != null
                setOnMenuItemClickListener { host.reload(); true }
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
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
        host.web.requestFocus()
        onUrl(url)
        host.load(url)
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
        if (!address.hasFocus()) address.setText(url)
        installButton.isEnabled = true
        backButton.isEnabled = host.web.canGoBack()
    }

    override fun onProgress(percent: Int) {
        progressBar.progress = percent
        progressBar.visibility = if (percent in 1..99) View.VISIBLE else View.GONE
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (!host.goBack()) super.onBackPressed()
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!host.onActivityResult(requestCode, resultCode, data)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle("browser", Bundle().apply { host.web.saveState(this) })
        super.onSaveInstanceState(outState)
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

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
}
