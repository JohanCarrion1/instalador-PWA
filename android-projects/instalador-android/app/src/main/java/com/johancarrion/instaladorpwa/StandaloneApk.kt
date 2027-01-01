package com.johancarrion.instaladorpwa

import android.content.Context
import android.graphics.Bitmap
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.johancarrion.apkkit.ApkBuilder
import com.johancarrion.apkkit.AppSpec
import com.johancarrion.apkkit.SignerKey
import com.johancarrion.core.ArionLinks
import com.johancarrion.core.PageZoom
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import javax.security.auth.x500.X500Principal

internal object StandaloneApk {
    private const val SIGNING_ALIAS = "standalone-pwa-signing"

    fun build(
        context: Context,
        info: PwaInfo,
        name: String,
        blockAds: Boolean,
        rules: Set<String>,
        zoom: Int,
        shareSession: Boolean
    ): File {
        val directory = File(context.cacheDir, "generated-apks").apply { mkdirs() }
        val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        directory.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }

        val output = File(directory, "${UUID.randomUUID()}.apk")
        val template = File.createTempFile("pwa-template", ".apk", context.cacheDir)
        try {
            context.assets.open("pwa-template.apk").use { input ->
                template.outputStream().use { input.copyTo(it) }
            }
            val config = JSONObject()
                .put("url", info.startUrl)
                .put("theme", String.format(Locale.ROOT, "#%06x", info.themeColor and 0xffffff))
                .put("blockAds", blockAds)
                .put("shareSession", shareSession)
                .put(ArionLinks.CONFIG_PACKAGE, context.packageName)
                .put(PageZoom.CONFIG_KEY, PageZoom.limit(zoom))
                .put("filterRules", JSONArray(rules.toList()))
            val icon = ByteArrayOutputStream().use {
                check(info.icon.compress(Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
            val spec = AppSpec(packageName(context.packageName, info.startUrl), name, config.toString(), icon)
            ApkBuilder.build(template, output, spec, signingKey())
            return output
        } finally {
            template.delete()
        }
    }

    fun packageName(installerPackage: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val id = digest.take(12).joinToString("") { "%02x".format(it.toInt() and 255) }
        return "pwa.$installerPackage.site$id"
    }

    @Synchronized
    fun signingCertificate(): ByteArray? =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getCertificate(SIGNING_ALIAS)?.encoded

    @Synchronized
    private fun signingKey(): SignerKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(SIGNING_ALIAS)) {
            val spec = KeyGenParameterSpec.Builder(SIGNING_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setCertificateSubject(X500Principal("CN=Instalador PWA"))
                .setCertificateSerialNumber(BigInteger.ONE)
                .setCertificateNotAfter(Calendar.getInstance().apply { add(Calendar.YEAR, 30) }.time)
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
                initialize(spec)
                generateKeyPair()
            }
        }

        val entry = store.getEntry(SIGNING_ALIAS, null) as KeyStore.PrivateKeyEntry
        return SignerKey(entry.privateKey, entry.certificateChain.map { it as X509Certificate })
    }
}
