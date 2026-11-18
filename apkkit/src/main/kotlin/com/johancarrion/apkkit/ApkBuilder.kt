package com.johancarrion.apkkit

import com.android.apksig.ApkSigner
import java.io.File
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

/** Datos de una PWA que se quieren "hornear" en la plantilla. */
class AppSpec(
    val packageName: String,
    val label: String,
    /** Contenido de assets/pwa.json (nombre, url, etc.). */
    val configJson: String,
    /** PNG cuadrado del ícono ya compuesto (fondo opaco + logo), 432x432 recomendado. */
    val iconPng: ByteArray
)

class SignerKey(val privateKey: PrivateKey, val certificates: List<X509Certificate>)

/**
 * Convierte la APK plantilla (:pwa) en una app nueva e independiente:
 * parcha paquete y nombre en el manifest, reemplaza el ícono, agrega la configuración, re-empaqueta y firma (v1+v2).
 */
object ApkBuilder {
    /** Debe coincidir con el applicationId por defecto de :pwa. */
    const val TEMPLATE_PACKAGE = "pwa.example.app"
    const val CONFIG_PATH = "assets/pwa.json"
    private const val ICON_SLOT = 432

    private val signatureFile = Regex("^META-INF/([^/]+\\.(SF|RSA|DSA|EC)|MANIFEST\\.MF)$", RegexOption.IGNORE_CASE)

    fun build(template: File, output: File, spec: AppSpec, signer: SignerKey) {
        output.parentFile?.mkdirs()
        val unsigned = File(output.parentFile, output.name + ".unsigned")
        try {
            writeUnsigned(template, unsigned, spec)
            sign(unsigned, output, signer)
        } finally {
            unsigned.delete()
        }
    }

    private fun writeUnsigned(template: File, dest: File, spec: AppSpec) {
        require(Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+").matches(spec.packageName)) {
            "Paquete inválido: ${spec.packageName}"
        }
        ZipFile(template).use { zip ->
            val entries = zip.entries().toList().filter { !it.isDirectory && !signatureFile.matches(it.name) }
            check(entries.none { it.name == CONFIG_PATH }) { "La plantilla ya trae $CONFIG_PATH" }
            val iconEntry = findIconSlot(zip, entries)
                ?: error("No se encontró el ícono de la plantilla (res/**/ic_launcher_fg.png)")

            ZipWriter(dest).use { out ->
                for (e in entries) {
                    val bytes = zip.getInputStream(e).use { it.readBytes() }
                    when (e.name) {
                        "AndroidManifest.xml" ->
                            out.add(e.name, AxmlPatcher.patch(bytes, TEMPLATE_PACKAGE, spec.packageName, spec.label), stored = false)
                        iconEntry -> out.add(e.name, spec.iconPng, stored = false)
                        // resources.arsc (y cualquier entrada que ya venía sin comprimir) debe ir sin comprimir y alineada
                        else -> out.add(e.name, bytes, stored = e.method == 0 || e.name == "resources.arsc")
                    }
                }
                out.add(CONFIG_PATH, spec.configJson.toByteArray(Charsets.UTF_8), stored = false)
            }
        }
    }

    /** El ícono es el único PNG 432x432 de res/ (aapt2 puede acortar el nombre de la ruta). */
    private fun findIconSlot(zip: ZipFile, entries: List<java.util.zip.ZipEntry>): String? {
        val pngs = entries.filter { it.name.startsWith("res/") && it.name.endsWith(".png") }
        pngs.firstOrNull { "ic_launcher_fg" in it.name }?.let { return it.name }
        return pngs.firstOrNull {
            val head = ByteArray(24)
            val n = zip.getInputStream(it).use { s ->
                var read = 0
                while (read < head.size) {
                    val r = s.read(head, read, head.size - read)
                    if (r < 0) break
                    read += r
                }
                read
            }
            n == 24 && int(head, 16) == ICON_SLOT && int(head, 20) == ICON_SLOT
        }?.name
    }

    private fun int(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun sign(input: File, output: File, signer: SignerKey) {
        val config = ApkSigner.SignerConfig.Builder("pwa", signer.privateKey, signer.certificates).build()
        ApkSigner.Builder(listOf(config))
            .setInputApk(input)
            .setOutputApk(output)
            .setMinSdkVersion(26)
            .setV1SigningEnabled(false) // minSdk 26: Android 8+ valida con v2
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(false)
            .setCreatedBy("Instalador PWA")
            .build()
            .sign()
    }
}
