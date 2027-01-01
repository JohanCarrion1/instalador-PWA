package com.johancarrion.instaladorpwa

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

internal class BrowserRecords(context: Context) {
    data class Page(val url: String, val title: String) {
        val label: String get() = title.ifBlank { Uri.parse(url).host ?: url }
    }

    enum class ListName { HISTORY, FAVORITES, CLOSED }

    private val prefs = context.getSharedPreferences("browser-records", Context.MODE_PRIVATE)

    fun list(name: ListName): List<Page> {
        val entries = JSONArray(prefs.getString(name.name, "[]"))
        return List(entries.length()) { index ->
            val entry = entries.getJSONObject(index)
            Page(entry.getString("url"), entry.optString("title"))
        }
    }

    fun remember(name: ListName, page: Page) =
        write(name, listOf(page) + list(name).filterNot { it.url == page.url }.take(79))

    fun remove(name: ListName, url: String) = write(name, list(name).filterNot { it.url == url })

    fun clear(name: ListName) { prefs.edit().remove(name.name).apply() }

    private fun write(name: ListName, pages: List<Page>) {
        val entries = JSONArray()
        pages.forEach { entries.put(JSONObject().put("url", it.url).put("title", it.title)) }
        prefs.edit().putString(name.name, entries.toString()).apply()
    }
}
