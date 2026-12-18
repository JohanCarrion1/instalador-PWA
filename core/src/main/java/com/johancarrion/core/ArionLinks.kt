package com.johancarrion.core

import android.content.Intent
import android.net.Uri

/** Launches web content with Arion's regular profile and a separate Android task. */
object ArionLinks {
    const val BROWSER_PACKAGE = "com.johancarrion.instaladorpwa"
    const val OPEN_WEB_APP = "$BROWSER_PACKAGE.OPEN_WEB_APP"

    fun webApp(url: String): Intent = Intent(OPEN_WEB_APP, Uri.parse(url))
        .setClassName(BROWSER_PACKAGE, "$BROWSER_PACKAGE.PwaActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_NEW_TASK)

    fun browser(url: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .setClassName(BROWSER_PACKAGE, "$BROWSER_PACKAGE.BrowserActivity")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}
