package com.johancarrion.instaladorpwa

import android.content.Context
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension

internal object GeckoBrowser {
    const val PAGE_TOOLS_ID = "page-tools@arion.local"
    const val PAGE_TOOLS_PORT = "arionPageTools"

    private var pageTools: GeckoResult<WebExtension>? = null

    fun runtime(context: Context): GeckoRuntime = GeckoRuntime.getDefault(context.applicationContext)

    fun pageTools(context: Context): GeckoResult<WebExtension> {
        pageTools?.let { return it }
        val controller = runtime(context).webExtensionController
        val result = controller.ensureBuiltIn("resource://android/assets/page-tools/", PAGE_TOOLS_ID)
            .then { extension ->
                if (extension == null) GeckoResult.fromValue(null)
                else controller.setAllowedInPrivateBrowsing(extension, true)
            }
        pageTools = result
        result.accept(null) { pageTools = null }
        return result
    }
}
