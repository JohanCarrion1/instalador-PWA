package com.johancarrion.instaladorpwa

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import com.johancarrion.core.ContentBlocker
import com.johancarrion.core.PageZoom
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var store: PwaStore
    private lateinit var urlInput: EditText
    private lateinit var searchBtn: Button
    private lateinit var status: TextView
    private lateinit var previewBox: LinearLayout
    private lateinit var previewIcon: ImageView
    private lateinit var nameInput: EditText
    private lateinit var previewUrl: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var installButton: Button
    private lateinit var adBlock: CheckBox
    private lateinit var sharedProfile: CheckBox

    private var current: PwaInfo? = null
    private var currentZoom = PageZoom.DEFAULT
    private val siteZoom by lazy { SiteZoom(this) }
    private var pendingApk: File? = null
    private val filters by lazy { getSharedPreferences("content-filters", MODE_PRIVATE) }

    internal companion object {
        const val ACTION_INSTALL = "com.johancarrion.instaladorpwa.INSTALL_WEB_APP"
        const val ACTION_SHORTCUT = "com.johancarrion.instaladorpwa.CREATE_WEB_SHORTCUT"
        const val CHOOSE_FILTERS = 7010
        const val INSTALL_PERMISSION = 7011
    }
    private val installOnly get() = intent.action == ACTION_INSTALL
    private val shortcutOnly get() = intent.action == ACTION_SHORTCUT
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PwaStore(this)
        buildUi()
        refreshList()
        pendingApk = savedInstanceState?.getString("pendingApk")?.let {
            File(File(cacheDir, "generated-apks"), it).takeIf(File::isFile)
        }

        if (intent.action == Intent.ACTION_SEND || installOnly || shortcutOnly) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val link = Regex("https?://\\S+").find(text)?.value ?: text.trim()
            if (link.isNotEmpty()) {
                urlInput.setText(link)
                search()
            }
        }
    }

    // ---------- UI (programática, sin librerías) ----------

    private fun buildUi() {
        val bg = BrowserChrome.background
        val card = BrowserChrome.surface
        val muted = BrowserChrome.secondary
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
        }

        content.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = "‹  Volver al navegador"
            isAllCaps = false
            setTextColor(BrowserChrome.accent)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-2, dp(48)))
        content.addView(TextView(this).apply {
            text = when {
                installOnly -> "Instalar app"
                shortcutOnly -> "Crear acceso directo"
                else -> "Instalar y crear acceso directo"
            }
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        content.addView(TextView(this).apply {
            text = if (shortcutOnly) "El icono abrirá la web con tu sesión de Arion."
            else "Elige la dirección y el nombre que aparecerán al instalar la web."
            textSize = 14f
            setTextColor(muted)
            setPadding(0, dp(6), 0, dp(18))
        })

        urlInput = EditText(this).apply {
            hint = "https://mi-pwa.com"
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSingleLine()
            setOnEditorActionListener { _, _, _ -> search(); true }
        }
        content.addView(urlInput, lp())

        searchBtn = Button(this).apply {
            text = "Buscar app"
            setOnClickListener { search() }
        }
        content.addView(searchBtn, lp(top = 8))

        status = TextView(this).apply {
            textSize = 14f
            setTextColor(muted)
            setPadding(0, dp(10), 0, dp(10))
        }
        content.addView(status)

        previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = BrowserChrome.shape(this@MainActivity, card, 18)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            visibility = View.GONE
        }
        previewIcon = ImageView(this)
        previewBox.addView(previewIcon, LinearLayout.LayoutParams(dp(84), dp(84)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        nameInput = EditText(this).apply {
            hint = "Nombre de la app"
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            setSingleLine()
            gravity = Gravity.CENTER
        }
        previewBox.addView(nameInput, lp(top = 8))
        previewUrl = TextView(this).apply {
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.CENTER
        }
        previewBox.addView(previewUrl, lp())
        adBlock = CheckBox(this).apply {
            text = "Bloquear anuncios y rastreadores"
            isChecked = false
        }
        if (!shortcutOnly) previewBox.addView(adBlock, lp(top = 8))
        if (!shortcutOnly) previewBox.addView(Button(this).apply {
            text = "Listas de bloqueo"
            setOnClickListener { showFilters() }
        }, lp())
        sharedProfile = CheckBox(this).apply {
            text = "Compartir sesión con Arion"
            isChecked = true
        }
        if (!shortcutOnly) previewBox.addView(sharedProfile, lp(top = 8))
        if (!shortcutOnly) previewBox.addView(TextView(this).apply {
            text = "Usa las mismas cuentas y datos del sitio que Arion. Desactívalo si quieres iniciar sesión por separado."
            setTextColor(muted)
        }, lp())
        installButton = Button(this).apply {
            text = "Instalar app"
            setOnClickListener { installStandalone() }
        }
        if (!shortcutOnly) previewBox.addView(installButton, lp(top = 12))
        if (!installOnly) previewBox.addView(Button(this).apply {
            text = "Crear acceso directo"
            setOnClickListener { installShortcut() }
        }, lp())
        content.addView(previewBox, lp())

        content.addView(TextView(this).apply {
            text = "Accesos directos"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(28), 0, dp(8))
        })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(content)
        })
    }

    // ---------- Lógica ----------

    private fun search() {
        val raw = urlInput.text.toString().trim()
        if (raw.isEmpty() || !searchBtn.isEnabled) return
        status.text = "Buscando…"
        previewBox.visibility = View.GONE
        current = null
        searchBtn.isEnabled = false
        val zoom = if (raw == intent.getStringExtra(Intent.EXTRA_TEXT) && intent.hasExtra(PageZoom.EXTRA)) {
            PageZoom.limit(intent.getIntExtra(PageZoom.EXTRA, PageZoom.DEFAULT))
        } else {
            siteZoom.level(PwaFetcher.normalize(raw))
        }
        io.execute {
            val result = runCatching { PwaFetcher.fetch(raw) }
            ui.post {
                if (isDestroyed || isFinishing) return@post
                searchBtn.isEnabled = true
                result.onSuccess { show(it, zoom) }
                    .onFailure { status.text = "No se pudo leer la página: ${it.message ?: it.javaClass.simpleName}" }
            }
        }
    }

    private fun show(info: PwaInfo, zoom: Int) {
        current = info
        currentZoom = zoom
        previewIcon.setImageBitmap(info.icon)
        nameInput.setText(info.name)
        previewUrl.text = info.startUrl
        previewBox.visibility = View.VISIBLE
        status.text = if (info.hasManifest) "PWA detectada." else "Puedes crear la app aunque la página no ofrezca instalación."
    }

    private fun installStandalone() {
        val info = current ?: return
        val name = nameInput.text.toString().trim().ifEmpty { info.name }
        val enabled = adBlock.isChecked
        val zoom = currentZoom
        val shareSession = sharedProfile.isChecked
        val rules = filters.getStringSet("rules", emptySet()).orEmpty().toSet()
        installButton.isEnabled = false
        searchBtn.isEnabled = false
        status.text = "Preparando APK…"
        io.execute {
            val result = runCatching {
                StandaloneApk.build(applicationContext, info, name, enabled, rules, zoom, shareSession)
            }
            ui.post {
                if (isDestroyed || isFinishing) return@post
                installButton.isEnabled = true
                searchBtn.isEnabled = true
                result.onSuccess { apk ->
                    if (shareSession) {
                        store.saveLinked(info.startUrl, name, info.themeColor, enabled)
                    }
                    pendingApk = apk
                    if (packageManager.canRequestPackageInstalls()) {
                        openPackageInstaller()
                    } else {
                        askForInstallPermission()
                    }
                }.onFailure { status.text = "No se pudo generar el APK: ${it.message ?: it.javaClass.simpleName}" }
            }
        }
    }

    private fun askForInstallPermission() {
        val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
        @Suppress("DEPRECATION")
        runCatching { startActivityForResult(settings, INSTALL_PERMISSION) }
            .onSuccess { status.text = "Permite instalar apps desde Arion y vuelve aquí." }
            .onFailure { status.text = "Este dispositivo no permite instalar desde esta fuente." }
    }

    private fun openPackageInstaller() {
        val apk = pendingApk ?: return
        pendingApk = null
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.generated-apks", apk)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("APK", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }.onSuccess { status.text = "Confirma la instalación en Android." }
            .onFailure { status.text = "Android no pudo abrir el APK: ${it.message}" }
    }

    private fun showFilters() {
        val count = filters.getStringSet("rules", emptySet()).orEmpty().size
        AlertDialog.Builder(this)
            .setTitle("Listas de bloqueo")
            .setMessage("Filtro integrado de anuncios y rastreadores. Puedes añadir una lista de dominios o un archivo hosts. Usa @@||dominio^ para permitir un dominio. Reglas importadas: $count.")
            .setNegativeButton("Cerrar", null)
            .setNeutralButton("Borrar lista") { _, _ ->
                filters.edit().remove("rules").apply()
                status.text = "Lista importada eliminada."
            }
            .setPositiveButton("Importar") { _, _ ->
                val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                @Suppress("DEPRECATION")
                runCatching { startActivityForResult(picker, CHOOSE_FILTERS) }
                    .onFailure { status.text = "No hay un selector de archivos disponible." }
            }
            .show()
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            INSTALL_PERMISSION -> if (packageManager.canRequestPackageInstalls()) {
                openPackageInstaller()
            } else {
                status.text = "Android requiere permiso para instalar el APK."
            }
            CHOOSE_FILTERS -> if (resultCode == RESULT_OK) {
                data?.data?.let(::importFilters)
            }
        }
    }

    private fun importFilters(uri: Uri) {
        io.execute {
            val result = runCatching {
                val rules = contentResolver.openInputStream(uri)?.use { ContentBlocker.readRules(it) }.orEmpty()
                require(rules.isNotEmpty()) { "El archivo no contiene reglas compatibles." }
                filters.edit().putStringSet("rules", rules).apply()
                rules.size
            }
            ui.post {
                if (isDestroyed || isFinishing) return@post
                result.onSuccess { status.text = "$it reglas importadas para las próximas instalaciones." }
                    .onFailure { status.text = "No se pudo importar la lista: ${it.message}" }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingApk?.let { outState.putString("pendingApk", it.name) }
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    private fun installShortcut() {
        val info = current ?: return
        val name = nameInput.text.toString().trim().ifEmpty { info.name }
        val sm = getSystemService(ShortcutManager::class.java)
        if (!sm.isRequestPinShortcutSupported) {
            status.text = "Tu launcher no permite fijar accesos directos."
            return
        }

        val id = PwaStore.idFor(info.startUrl)
        store.iconFile(id).also { it.parentFile?.mkdirs() }.outputStream().use {
            info.icon.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        store.save(SavedPwa(id, name, info.startUrl, info.themeColor))

        val launch = Intent(this, PwaActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(info.startUrl)
            putExtra(PwaActivity.EXTRA_NAME, name)
            putExtra(PwaActivity.EXTRA_ID, id)
            putExtra(PwaActivity.EXTRA_COLOR, info.themeColor)
            putExtra(PageZoom.EXTRA, currentZoom)
        }
        val shortcut = ShortcutInfo.Builder(this, id)
            .setShortLabel(name)
            .setLongLabel(name)
            .setIcon(Icon.createWithAdaptiveBitmap(info.icon))
            .setIntent(launch)
            .build()

        runCatching { sm.enableShortcuts(listOf(id)) }
        sm.requestPinShortcut(shortcut, null)
        status.text = "Confirma el acceso directo en el diálogo del sistema."
        refreshList()
    }

    private fun refreshList() {
        listBox.removeAllViews()
        val items = store.all()
        if (items.isEmpty()) {
            listBox.addView(TextView(this).apply {
                text = "Aún no has instalado ninguna."
                setTextColor(Color.parseColor("#9AA0A6"))
            })
            return
        }
        for (p in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val img = ImageView(this)
            BitmapFactory.decodeFile(store.iconFile(p.id).path)?.let { img.setImageBitmap(it) }
            row.addView(img, LinearLayout.LayoutParams(dp(48), dp(48)))

            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, dp(12), 0)
            }
            texts.addView(TextView(this).apply { text = p.name; setTextColor(Color.WHITE); textSize = 16f })
            texts.addView(TextView(this).apply {
                text = Uri.parse(p.url).host ?: p.url
                setTextColor(Color.parseColor("#9AA0A6"))
                textSize = 12f
            })
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            row.addView(Button(this).apply {
                text = "Quitar"
                setOnClickListener { confirmRemove(p) }
            })
            listBox.addView(row)
        }
    }

    private fun confirmRemove(p: SavedPwa) {
        AlertDialog.Builder(this)
            .setTitle("Quitar ${p.name}")
            .setMessage("Se elimina de la lista y el acceso directo queda desactivado. Si sigue en tu pantalla de inicio, mantenlo presionado para borrarlo.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Quitar") { _, _ ->
                runCatching {
                    getSystemService(ShortcutManager::class.java).disableShortcuts(listOf(p.id), "App eliminada")
                }
                store.remove(p.id)
                refreshList()
            }
            .show()
    }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
