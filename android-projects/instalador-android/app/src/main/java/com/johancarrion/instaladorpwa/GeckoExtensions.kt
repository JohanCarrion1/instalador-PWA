package com.johancarrion.instaladorpwa

import android.app.Activity
import android.app.AlertDialog
import android.net.Uri
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

internal class GeckoExtensions(
    private val activity: Activity,
    private val sheets: BrowserSettings,
    private val openInTab: (String) -> Unit,
    private val openOptions: (String) -> Unit
) {
    private val controller get() = GeckoBrowser.runtime(activity).webExtensionController
    private var installing = false
    private val available get() = !activity.isFinishing && !activity.isDestroyed

    fun show() {
        controller.list().accept({ extensions ->
            if (available) showList(extensions.orEmpty().filter { it.id != GeckoBrowser.PAGE_TOOLS_ID })
        }, { feedback("No se pudo consultar las extensiones.") })
    }

    private fun showList(extensions: List<WebExtension>) {
        val entries = mutableListOf(
            BrowserSettings.Entry("Catálogo de Firefox", "uBlock Origin", "Bloqueo de contenido", mark = "↓") {
                install("https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi")
            },
            BrowserSettings.Entry("Catálogo de Firefox", "Dark Reader", "Temas oscuros para páginas web", mark = "↓") {
                install("https://addons.mozilla.org/firefox/downloads/latest/darkreader/latest.xpi")
            },
            BrowserSettings.Entry("Catálogo de Firefox", "Instalar desde un enlace de Mozilla", mark = "+") { enterUrl() },
            BrowserSettings.Entry("Catálogo de Firefox", "Explorar complementos", mark = "↗") {
                openInTab("https://addons.mozilla.org/android/")
            }
        )
        val installed = extensions.map { extension ->
            BrowserSettings.Entry(
                "Instaladas",
                extension.metaData.name ?: extension.id,
                if (extension.metaData.enabled) "Activada" else "Desactivada",
                mark = "◇"
            ) { manage(extension) }
        }
        sheets.show("Extensiones de Firefox", installed + entries, expanded = true)
    }

    private fun manage(extension: WebExtension) {
        val entries = mutableListOf(
            BrowserSettings.Entry("", "Activar extensión", checked = extension.metaData.enabled) {
                val action = if (extension.metaData.enabled) ::disable else ::enable
                action(extension).accept({ show() }, { feedback("No se pudo cambiar el estado de la extensión.") })
            }
        )
        if (extension.metaData.incognito != "not_allowed") {
            entries += BrowserSettings.Entry("", "Permitir en incógnito", checked = extension.metaData.allowedInPrivateBrowsing) {
                controller.setAllowedInPrivateBrowsing(extension, !extension.metaData.allowedInPrivateBrowsing)
                    .accept({ show() }, { feedback("No se pudo cambiar el permiso de incógnito.") })
            }
        }
        extension.metaData.optionsPageUrl?.takeIf { Uri.parse(it).scheme == "moz-extension" }?.let { url ->
            entries += BrowserSettings.Entry("", "Configuración de la extensión", mark = "⚙") { openOptions(url) }
        }
        entries += BrowserSettings.Entry("", "Quitar extensión", mark = "×") {
            AlertDialog.Builder(activity).setTitle("Quitar extensión")
                .setMessage(extension.metaData.name ?: extension.id)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Quitar") { _, _ ->
                    controller.uninstall(extension).accept({ show() }, { feedback("No se pudo quitar la extensión.") })
                }.show()
        }
        sheets.show(extension.metaData.name ?: extension.id, entries)
    }

    private fun enable(extension: WebExtension) =
        controller.enable(extension, WebExtensionController.EnableSource.USER)

    private fun disable(extension: WebExtension) =
        controller.disable(extension, WebExtensionController.EnableSource.USER)

    private fun enterUrl() {
        val input = EditText(activity).apply {
            hint = "https://addons.mozilla.org/…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        val dialog = AlertDialog.Builder(activity).setTitle("Instalar extensión")
            .setMessage("Pega el enlace de descarga del archivo XPI firmado por Mozilla.")
            .setView(input)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Continuar", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val url = input.text.toString().trim()
                val uri = Uri.parse(url)
                if (uri.scheme != "https" || uri.host != "addons.mozilla.org" || uri.userInfo != null ||
                    !uri.path.orEmpty().contains("/downloads/") || !uri.path.orEmpty().endsWith(".xpi")
                ) {
                    input.error = "Usa un enlace HTTPS de descarga .xpi de addons.mozilla.org"
                    return@setOnClickListener
                }
                dialog.dismiss()
                install(url)
            }
        }
        dialog.show()
    }

    private fun install(url: String) {
        if (!available || installing) return
        installing = true
        controller.setPromptDelegate(object : WebExtensionController.PromptDelegate {
            override fun onInstallPromptRequest(
                extension: WebExtension,
                permissions: Array<out String>,
                origins: Array<out String>,
                dataCollectionPermissions: Array<out String>,
            ): GeckoResult<WebExtension.PermissionPromptResponse> {
                val result = GeckoResult<WebExtension.PermissionPromptResponse>()
                fun finish(allowed: Boolean) {
                    result.complete(WebExtension.PermissionPromptResponse(allowed, false, false))
                }
                if (!available) {
                    finish(false)
                    return result
                }
                val requested = (permissions.asList() + origins.asList() + dataCollectionPermissions.asList()).distinct()
                val description = requested.joinToString("\n") { "• $it" }.ifBlank { "Sin permisos adicionales." }
                AlertDialog.Builder(activity)
                    .setTitle("Instalar ${extension.metaData.name ?: extension.id}")
                    .setMessage(description)
                    .setNegativeButton("Cancelar") { _, _ -> finish(false) }
                    .setPositiveButton("Instalar") { _, _ -> finish(true) }
                    .setOnCancelListener { finish(false) }
                    .show()
                return result
            }
        })
        controller.install(url).accept({ extension ->
            installing = false
            controller.setPromptDelegate(null)
            feedback("Extensión instalada: ${extension?.metaData?.name ?: "Firefox"}")
            show()
        }, {
            installing = false
            controller.setPromptDelegate(null)
            feedback("La instalación se canceló o Mozilla rechazó la extensión.")
        })
    }

    private fun feedback(text: String) {
        if (available) Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
    }
}
