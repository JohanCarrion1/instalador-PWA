package com.johancarrion.instaladorpwa

import android.content.Context
import com.johancarrion.core.PageZoom

internal class SiteZoom(context: Context) {
    private val prefs = context.getSharedPreferences("site-page-zoom", Context.MODE_PRIVATE)

    fun level(url: String): Int = savedLevel(url) ?: PageZoom.DEFAULT

    fun savedLevel(url: String): Int? {
        val site = PageZoom.siteHost(url) ?: return null
        val percent = prefs.getInt(site, 0)
        return if (percent == 0) null else PageZoom.limit(percent)
    }

    fun save(url: String, percent: Int) {
        val site = PageZoom.siteHost(url) ?: return
        prefs.edit().putInt(site, PageZoom.limit(percent)).apply()
    }
}
