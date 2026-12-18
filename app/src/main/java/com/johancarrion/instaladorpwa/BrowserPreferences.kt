package com.johancarrion.instaladorpwa

import android.content.Context
import android.net.Uri

internal enum class SearchEngine(val label: String, private val endpoint: String, private val parameter: String = "q") {
    BRAVE("Brave Search", "https://search.brave.com/search"),
    GOOGLE("Google", "https://www.google.com/search"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/"),
    QWANT("Qwant", "https://www.qwant.com/"),
    BING("Bing", "https://www.bing.com/search"),
    STARTPAGE("Startpage", "https://www.startpage.com/sp/search", "query");

    fun search(query: String): String =
        Uri.parse(endpoint).buildUpon().appendQueryParameter(parameter, query).build().toString()
}

internal enum class BrowserRenderer(val label: String) { GECKO("GeckoView"), LEGACY("WebView de Android") }

internal class BrowserPreferences(private val context: Context) {
    private val prefs = context.getSharedPreferences("browser-settings", Context.MODE_PRIVATE)

    var renderer: BrowserRenderer
        get() {
            val stored = prefs.getString("renderer", null)
            BrowserRenderer.entries.firstOrNull { it.name == stored }?.let { return it }
            val selected = if (context.getSharedPreferences("browser-tabs", Context.MODE_PRIVATE).contains("tabs")) {
                BrowserRenderer.LEGACY
            } else BrowserRenderer.GECKO
            renderer = selected
            return selected
        }
        set(value) { prefs.edit().putString("renderer", value.name).apply() }

    fun engine(privateMode: Boolean): SearchEngine {
        val selected = prefs.getString(engineKey(privateMode), null)
        return SearchEngine.entries.firstOrNull { it.name == selected }
            ?: if (privateMode) SearchEngine.DUCKDUCKGO else SearchEngine.BRAVE
    }

    fun setEngine(privateMode: Boolean, engine: SearchEngine) {
        prefs.edit().putString(engineKey(privateMode), engine.name).apply()
    }

    private fun engineKey(privateMode: Boolean) = if (privateMode) "private-engine" else "engine"

    private val privateExceptions = mutableSetOf<String>()

    fun siteBlockingPaused(host: String, privateMode: Boolean): Boolean =
        if (privateMode) host in privateExceptions else prefs.getBoolean("blocking-paused:$host", false)

    fun setSiteBlockingPaused(host: String, paused: Boolean, privateMode: Boolean) {
        if (privateMode) {
            if (paused) privateExceptions.add(host) else privateExceptions.remove(host)
        } else {
            if (paused) prefs.edit().putBoolean("blocking-paused:$host", true).apply()
            else prefs.edit().remove("blocking-paused:$host").apply()
        }
    }

    var recentQuickLinks: Boolean
        get() = prefs.getBoolean("recent-quick-links", false)
        set(enabled) { prefs.edit().putBoolean("recent-quick-links", enabled).apply() }

    var darkPages: Boolean
        get() = prefs.getBoolean("dark-pages", false)
        set(enabled) { prefs.edit().putBoolean("dark-pages", enabled).apply() }

    var blockPopups: Boolean
        get() = prefs.getBoolean("block-popups", true)
        set(enabled) { prefs.edit().putBoolean("block-popups", enabled).apply() }

    var thirdPartyCookies: Boolean
        get() = prefs.getBoolean("third-party-cookies", true)
        set(enabled) { prefs.edit().putBoolean("third-party-cookies", enabled).apply() }
}
