package com.johancarrion.instaladorpwa

import android.content.Context
import com.johancarrion.core.PageZoom

internal class SiteZoom(context: Context) {
    private val prefs = context.getSharedPreferences("site-page-zoom", Context.MODE_PRIVATE)

    fun level(url: String): Int {
        val site = PageZoom.siteHost(url) ?: return PageZoom.DEFAULT
        return PageZoom.limit(prefs.getInt(site, PageZoom.DEFAULT))
    }

    fun save(url: String, percent: Int) {
        val site = PageZoom.siteHost(url) ?: return
        if (percent == PageZoom.DEFAULT) prefs.edit().remove(site).apply()
        else prefs.edit().putInt(site, PageZoom.limit(percent)).apply()
    }
}
