package com.johancarrion.apkkit

import com.android.apksig.ApkVerifier
import com.android.apksig.apk.ApkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.ZipFile
import javax.imageio.ImageIO

class ApkBuilderTest {
    private val outDir = File(System.getProperty("apk.out")).apply { mkdirs() }

    private fun template(): File =
        File(System.getProperty("template.dir")).listFiles { f -> f.name.endsWith(".apk") }!!.first()

    private fun signer(): SignerKey {
        val ks = File(outDir, "test.p12").also { it.delete() }
        val keytool = File(System.getProperty("java.home"), "bin/keytool").absolutePath
        val p = ProcessBuilder(
            keytool, "-genkeypair", "-keystore", ks.path, "-storetype", "PKCS12", "-alias", "k",
            "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650",
            "-storepass", "pass123", "-keypass", "pass123", "-dname", "CN=Test"
        ).redirectErrorStream(true).start()
        p.inputStream.readBytes()
        assertEquals("keytool falló", 0, p.waitFor())
        val store = KeyStore.getInstance("PKCS12").apply { ks.inputStream().use { load(it, "pass123".toCharArray()) } }
        return SignerKey(
            store.getKey("k", "pass123".toCharArray()) as PrivateKey,
            listOf(store.getCertificate("k") as X509Certificate)
        )
    }

    private fun png(): ByteArray {
        val img = BufferedImage(432, 432, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until 432) for (y in 0 until 432) img.setRGB(x, y, 0xFF3366CC.toInt())
        return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
    }

    private fun build(pkg: String, label: String, name: String): File {
        val out = File(outDir, name)
        ApkBuilder.build(
            template(), out,
            AppSpec(pkg, label, """{"name":"$label","url":"https://example.org/"}""", png()),
            signer()
        )
        return out
    }

    @Test
    fun patchesPackageLabelAndSigns() {
        val label = "MiMo Studio ñ"
        val out = build("pwa.com.xiaomimimo.aistudio", label, "demo.apk")

        // Firma v1 + v2 válida
        val result = ApkVerifier.Builder(out).setMinCheckedPlatformVersion(26).build().verify()
        println("errores: ${result.errors}")
        assertTrue("La firma no verifica: ${result.errors}", result.isVerified)
        assertTrue("Falta firma v2", result.isVerifiedUsingV2Scheme)
        assertTrue("Falta firma v1", result.isVerifiedUsingV1Scheme)

        ZipFile(out).use { zip ->
            val manifest = zip.getInputStream(zip.getEntry("AndroidManifest.xml")).use { it.readBytes() }
            assertEquals("pwa.com.xiaomimimo.aistudio", ApkUtils.getPackageNameFromBinaryAndroidManifest(ByteBuffer.wrap(manifest)))
            val strings = AxmlPatcher.readStrings(manifest)
            assertTrue("Falta el nombre", label in strings)
            assertTrue("Quedó el paquete viejo", strings.none { it == ApkBuilder.TEMPLATE_PACKAGE || it.startsWith(ApkBuilder.TEMPLATE_PACKAGE + ".") })

            val cfg = zip.getInputStream(zip.getEntry(ApkBuilder.CONFIG_PATH)).use { String(it.readBytes()) }
            assertTrue(cfg.contains("example.org"))
            assertTrue("resources.arsc debe ir sin comprimir", zip.getEntry("resources.arsc").method == 0)
        }
    }

    @Test
    fun differentAppsHaveDifferentPackages() {
        build("pwa.com.openai.chatgpt", "ChatGPT", "chatgpt.apk")
        build("pwa.com.deepseek.chat", "DeepSeek", "deepseek.apk")
    }
}
