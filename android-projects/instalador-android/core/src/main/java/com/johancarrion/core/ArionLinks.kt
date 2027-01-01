package com.johancarrion.core

import android.content.Intent
import android.net.Uri

/** Launches web content with Arion's regular profile and a separate Android task. */
object ArionLinks {
    const val LEGACY_PACKAGE = "com.johancarrion.instaladorpwa"
    const val BROWSER_PACKAGE = "com.johancarrion.arion"
    const val DEBUG_PACKAGE = "$BROWSER_PACKAGE.debug"
    const val CONFIG_PACKAGE = "arionPackage"
    const val OPEN_WEB_APP = "$LEGACY_PACKAGE.OPEN_WEB_APP"

    fun installerPackage(configuredPackage: String): String = when (configuredPackage) {
        BROWSER_PACKAGE, DEBUG_PACKAGE -> configuredPackage
        else -> LEGACY_PACKAGE
    }

    fun webApp(url: String, installerPackage: String): Intent = Intent(OPEN_WEB_APP, Uri.parse(url))
        .setClassName(installerPackage, "$LEGACY_PACKAGE.PwaActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_NEW_TASK)

    fun browser(url: String, installerPackage: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .setClassName(installerPackage, "$LEGACY_PACKAGE.BrowserActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}
