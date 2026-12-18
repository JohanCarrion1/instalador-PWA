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

internal class BrowserPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("browser-settings", Context.MODE_PRIVATE)

    fun engine(privateMode: Boolean): SearchEngine {
        val selected = prefs.getString(engineKey(privateMode), null)
        return SearchEngine.entries.firstOrNull { it.name == selected }
            ?: if (privateMode) SearchEngine.DUCKDUCKGO else SearchEngine.BRAVE
    }

    fun setEngine(privateMode: Boolean, engine: SearchEngine) {
        prefs.edit().putString(engineKey(privateMode), engine.name).apply()
    }

    private fun engineKey(privateMode: Boolean) = if (privateMode) "private-engine" else "engine"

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
