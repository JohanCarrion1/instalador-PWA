package com.johancarrion.instaladorpwa

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import com.johancarrion.core.PageZoom

/** Las apps generadas por este instalador pueden consultar el zoom de su propio sitio. */
class SiteZoomProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != PageZoom.METHOD_LEVEL) return null
        val ctx = context ?: return null
        val url = arg ?: return null
        if (PageZoom.siteHost(url) == null) return null
        val app = callingPackage ?: return null
        if (app != StandaloneApk.packageName(ctx.packageName, url)) return null
        val certificate = runCatching { StandaloneApk.signingCertificate() }.getOrNull() ?: return null
        if (!signedByInstaller(ctx.packageManager, app, certificate)) return null
        return SiteZoom(ctx).savedLevel(url)?.let { level ->
            Bundle().apply { putInt(PageZoom.CONFIG_KEY, level) }
        }
    }

    private fun signedByInstaller(manager: PackageManager, app: String, certificate: ByteArray): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                manager.hasSigningCertificate(app, certificate, PackageManager.CERT_INPUT_RAW_X509)
            } else {
                @Suppress("DEPRECATION")
                manager.getPackageInfo(app, PackageManager.GET_SIGNATURES).signatures
                    ?.any { it.toByteArray().contentEquals(certificate) } == true
            }
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
