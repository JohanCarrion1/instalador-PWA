package com.johancarrion.instaladorpwa

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView

internal class BrowserSettings(private val activity: Activity) {
    data class Entry(
        val section: String,
        val title: String,
        val detail: String = "",
        val enabled: Boolean = true,
        val checked: Boolean? = null,
        val mark: String? = null,
        val selected: Boolean? = null,
        val action: () -> Unit
    )

    fun show(
        title: String,
        entries: List<Entry>,
        searchable: Boolean = false,
        shortcuts: List<Entry> = emptyList(),
        subtitle: String? = null,
        expanded: Boolean = false
    ) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val maxHeight = minOf(activity.resources.configuration.screenHeightDp * 0.85f, 660f).toInt()
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = BrowserChrome.shape(activity, BrowserChrome.surface, 26)
            setPadding(dp(16), dp(12), dp(16), dp(14))
            isFocusableInTouchMode = true
        }
        val headings = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        headings.addView(label(title, 23f, BrowserChrome.text).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        subtitle?.let { headings.addView(label(it, 13f, BrowserChrome.secondary)) }
        content.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(headings, LinearLayout.LayoutParams(0, -2, 1f))
            addView(label("×", 27f, BrowserChrome.secondary).apply {
                gravity = Gravity.CENTER
                background = BrowserChrome.button(activity, BrowserChrome.card, 16)
                contentDescription = "Cerrar"
                isFocusable = true
                setOnClickListener { dialog.dismiss() }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
        })
        if (shortcuts.isNotEmpty()) {
            val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            shortcuts.forEach { shortcut ->
                val control = label(shortcut.mark.orEmpty(), 21f, BrowserChrome.accent).apply {
                    gravity = Gravity.CENTER
                    contentDescription = shortcut.title
                    background = BrowserChrome.button(activity, BrowserChrome.card, 15)
                    isEnabled = shortcut.enabled
                    alpha = if (shortcut.enabled) 1f else 0.38f
                    if (shortcut.enabled) {
                        isFocusable = true
                        setOnClickListener { dialog.dismiss(); shortcut.action() }
                    }
                }
                row.addView(control, LinearLayout.LayoutParams(0, dp(47), 1f).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                })
            }
            content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }

        val results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply {
            clipToPadding = false
            addView(results)
        }

        fun render(query: String) {
            results.removeAllViews()
            val visible = entries.filter {
                query.isBlank() || "${it.section} ${it.title} ${it.detail}".contains(query.trim(), ignoreCase = true)
            }
            if (visible.isEmpty()) {
                results.addView(label("Sin resultados", 15f, BrowserChrome.secondary))
                return
            }
            visible.groupBy { it.section }.forEach { (section, group) ->
                if (section.isNotBlank()) {
                    results.addView(label(section, 13f, BrowserChrome.accent).apply {
                        setPadding(dp(4), dp(13), dp(4), dp(6))
                    })
                }
                group.forEach { entry ->
                    val row = LinearLayout(activity).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = dp(49)
                        setPadding(dp(12), dp(6), dp(10), dp(6))
                        background = BrowserChrome.button(activity, BrowserChrome.card, 12)
                        alpha = if (entry.enabled) 1f else 0.6f
                    }
                    entry.mark?.let {
                        row.addView(label(it, 18f, BrowserChrome.accent).apply {
                            gravity = Gravity.CENTER
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        }, LinearLayout.LayoutParams(dp(34), -2))
                    }
                    val labels = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(label(entry.title, 16f, BrowserChrome.text).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        })
                        if (entry.detail.isNotBlank()) {
                            addView(label(entry.detail, 13f, BrowserChrome.secondary))
                        }
                    }
                    row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) })
                    val toggle = when {
                        entry.selected != null -> RadioButton(activity).apply { isChecked = entry.selected }
                        entry.checked != null -> CheckBox(activity).apply { isChecked = entry.checked }
                        else -> null
                    }
                    toggle?.apply {
                        buttonTintList = ColorStateList.valueOf(BrowserChrome.accent)
                        isClickable = false
                        isFocusable = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        row.addView(this)
                        row.contentDescription = listOf(
                            entry.title, entry.detail,
                            when {
                                entry.selected != null && isChecked -> "Seleccionado"
                                entry.selected != null -> "Disponible"
                                isChecked -> "Activado"
                                else -> "Desactivado"
                            }
                        ).filter(String::isNotBlank).joinToString(", ")
                    }
                    if (entry.enabled) {
                        row.isFocusable = true
                        row.setOnClickListener { dialog.dismiss(); entry.action() }
                    }
                    results.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
                }
            }
        }

        if (searchable) {
            content.addView(EditText(activity).apply {
                hint = "Buscar en configuración"
                setSingleLine()
                setTextColor(BrowserChrome.text)
                setHintTextColor(BrowserChrome.secondary)
                background = BrowserChrome.shape(activity, BrowserChrome.background, 14)
                setPadding(dp(14), 0, dp(14), 0)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render(s.toString())
                    override fun afterTextChanged(s: Editable?) = Unit
                })
            }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        }
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        content.requestFocus()
        render("")
        dialog.setContentView(content)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            val sheetHeight = if (expanded || searchable) maxHeight else minOf(maxHeight, 106 + entries.size * 59)
            setLayout(dp(minOf(activity.resources.configuration.screenWidthDp - 20, 520)), dp(sheetHeight))
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
    }

    private fun label(value: String, size: Float, color: Int) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()
}
