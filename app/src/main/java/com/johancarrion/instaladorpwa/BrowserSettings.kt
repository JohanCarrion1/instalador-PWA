package com.johancarrion.instaladorpwa

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextWatcher
import android.text.Editable
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Settings and extension controls use the same browser actions as the overflow menu. */
internal class BrowserSettings(private val activity: Activity) {
    data class Entry(
        val section: String,
        val title: String,
        val detail: String,
        val enabled: Boolean = true,
        val checked: Boolean? = null,
        val action: () -> Unit
    )

    fun show(title: String, entries: List<Entry>, searchable: Boolean = false) {
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(6), dp(18), dp(12))
        }
        val results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply { addView(results) }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(content)
            .setNegativeButton("Cerrar", null)
            .create()

        fun render(query: String) {
            results.removeAllViews()
            val visible = entries.filter {
                query.isBlank() || "${it.section} ${it.title} ${it.detail}".contains(query.trim(), ignoreCase = true)
            }
            if (visible.isEmpty()) {
                results.addView(label("Sin resultados", 15f, MUTED))
            }
            visible.groupBy { it.section }.forEach { (section, group) ->
                results.addView(label(section, 13f, ACCENT).apply {
                    setPadding(dp(4), dp(14), dp(4), dp(6))
                })
                group.forEach { entry ->
                    val row = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        minimumHeight = dp(60)
                        setPadding(dp(14), dp(10), dp(14), dp(10))
                        background = GradientDrawable().apply {
                            setColor(CARD)
                            cornerRadius = dp(12).toFloat()
                        }
                        alpha = if (entry.enabled) 1f else 0.65f
                    }
                    fun open() {
                        dialog.dismiss()
                        entry.action()
                    }
                    val entryTitle = if (entry.checked == null) label(entry.title, 16f, Color.WHITE)
                    else CheckBox(activity).apply {
                        text = entry.title
                        isChecked = entry.checked
                        isEnabled = entry.enabled
                        setOnClickListener { open() }
                    }
                    row.addView(entryTitle)
                    row.addView(label(entry.detail, 13f, MUTED).apply { setPadding(0, dp(3), 0, 0) })
                    if (entry.enabled) {
                        row.isFocusable = true
                        row.setOnClickListener { open() }
                    }
                    results.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
                }
            }
        }

        if (searchable) {
            content.addView(EditText(activity).apply {
                hint = "Buscar en configuración"
                setSingleLine()
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render(s.toString())
                    override fun afterTextChanged(s: Editable?) = Unit
                })
            })
        }
        content.addView(scroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        content.isFocusableInTouchMode = true
        content.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        render("")
        dialog.show()
        scroll.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
    }

    private fun label(value: String, size: Float, color: Int) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private companion object {
        const val CARD = 0xFF202440.toInt()
        const val MUTED = 0xFFC1C5DA.toInt()
        const val ACCENT = 0xFFCCB9FF.toInt()
    }
}
