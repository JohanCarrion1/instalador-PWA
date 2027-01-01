package com.johancarrion.instaladorpwa

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal class BrowserHome(
    context: Context,
    private val incognito: Boolean,
    private val open: (String) -> Unit,
    private val protection: () -> Unit,
    private val toggleQuickLinks: () -> Unit
) : FrameLayout(context) {
    private val protectionCount = text("", 27f, ACCENT, medium = true)
    private val protectionState = text("", 13f, MUTED)
    private val quickLinks = LinearLayout(context)
    private val quickLinkMode = text("Favoritos", 13f, ACCENT, medium = true)
    private val recent = LinearLayout(context)
    private val recentTitle = text("", 16f, INK, medium = true)
    private val recentHost = text("", 13f, MUTED)

    init {
        isFocusableInTouchMode = true
        setBackgroundColor(NIGHT)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.arion_home_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(MATCH, MATCH))
        addView(View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x50090C1C, 0x15090C1C, 0xD1090C1C.toInt())
            )
        }, LayoutParams(MATCH, MATCH))

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(30), dp(22), dp(20))
            addView(brand())
            if (!incognito) addView(protectionCard(), row(top = 24))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(text("Accesos rápidos", 15f, INK, medium = true), LinearLayout.LayoutParams(0, WRAP, 1f))
                if (!incognito) addView(quickLinkMode.apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(12), 0, dp(12), 0)
                    background = interactiveSurface(BrowserChrome.card, 14)
                    isFocusable = true
                    setOnClickListener { toggleQuickLinks() }
                }, LinearLayout.LayoutParams(WRAP, dp(48)))
            }, row(top = 18))
            addView(quickLinks, row(top = 6))
            addView(recentCard(), row(top = 18))
        }
        addView(ScrollView(context).apply {
            isFillViewport = true
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }, LayoutParams(MATCH, MATCH))
        showQuickLinks(emptyList(), showRecent = false)
    }

    fun showProtection(enabled: Boolean, blocked: Int) {
        protectionCount.text = blocked.toString()
        protectionState.text = if (enabled) "Protección activa" else "Protección pausada"
    }

    private fun protectionCard() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = interactiveSurface(0xE3193038.toInt(), 20)
        setPadding(dp(16), dp(12), dp(14), dp(12))
        isFocusable = true
        setOnClickListener { protection() }
        addView(ImageView(context).apply {
            setImageResource(R.drawable.arion_ic_shield_done_filled)
            imageTintList = ColorStateList.valueOf(ACCENT)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(21), dp(21)).apply { marginEnd = dp(12) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text("Anuncios y rastreadores bloqueados", 14f, INK, medium = true))
            addView(protectionState, row(top = 4))
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(protectionCount, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(12) })
    }

    fun showRecent(url: String?, title: String?) {
        recent.visibility = if (url == null) GONE else VISIBLE
        if (url == null) {
            recent.setOnClickListener(null)
            return
        }
        val site = Uri.parse(url).host ?: url
        recentTitle.text = title?.takeIf { it.isNotBlank() } ?: site
        recentHost.text = site
        recent.contentDescription = "Continuar en ${recentTitle.text}, $site"
        recent.setOnClickListener { open(url) }
    }

    private fun brand() = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        addView(ImageView(context).apply {
            setImageResource(R.mipmap.ic_launcher)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(54), dp(54)))
        addView(text(if (incognito) "Incógnito" else context.getString(R.string.app_name), 42f, INK, medium = true).apply {
            letterSpacing = -0.055f
            accessibilityHeading(true)
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { marginStart = dp(10) })
    }

    fun showQuickLinks(pages: List<BrowserRecords.Page>, showRecent: Boolean) {
        quickLinks.removeAllViews()
        quickLinkMode.text = if (showRecent) "Recientes ↔" else "Favoritos ↔"
        quickLinkMode.contentDescription = if (showRecent) "Mostrar favoritos" else "Mostrar sitios recientes"
        val links = if (pages.isEmpty()) listOf(
            Shortcut("MiMo Studio", "M", "https://mimo.mi.com/studio/#/c", 0xFF315B66.toInt()),
            Shortcut("Google", "G", "https://www.google.com/", 0xFF345D51.toInt()),
            Shortcut("Wikipedia", "W", "https://es.wikipedia.org/", 0xFF365968.toInt())
        ) else pages.distinctBy { Uri.parse(it.url).host }.take(4).map { page ->
            Shortcut(page.label, page.label.take(1).uppercase(), page.url, BrowserChrome.card)
        }
        links.forEachIndexed { index, item ->
            quickLinks.addView(shortcut(item), LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                if (index > 0) marginStart = dp(8)
            })
        }
    }

    private fun shortcut(item: Shortcut) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(4), dp(12), dp(4), dp(12))
        background = interactiveSurface(0xE3193038.toInt(), 18)
        isFocusable = true
        contentDescription = item.name
        setOnClickListener { open(item.url) }

        addView(text(item.initial, 19f, INK, medium = true).apply {
            gravity = Gravity.CENTER
            background = surface(item.tint, 14)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        addView(text(item.name, 13f, INK, medium = true).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, row(top = 8))
    }

    private fun recentCard() = recent.apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(15), dp(13), dp(15), dp(13))
        background = interactiveSurface(0xEF1A3038.toInt(), 22)
        visibility = GONE
        isFocusable = true

        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(text("Continuar", 12f, ACCENT, medium = true))
            recentTitle.maxLines = 1
            recentTitle.ellipsize = TextUtils.TruncateAt.END
            addView(recentTitle, row(top = 4))
            recentHost.maxLines = 1
            recentHost.ellipsize = TextUtils.TruncateAt.END
            addView(recentHost, row(top = 2))
        }
        addView(details, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(text("›", 27f, ACCENT).apply {
            gravity = Gravity.CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(28), WRAP))
    }

    private fun text(label: String, size: Float, color: Int, medium: Boolean = false) =
        TextView(context).apply {
            text = label
            textSize = size
            setTextColor(color)
            if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

    private fun View.accessibilityHeading(heading: Boolean) {
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = heading
    }

    private fun interactiveSurface(color: Int, radius: Int) = RippleDrawable(
        ColorStateList.valueOf(0x3EC4B9FF), surface(color, radius), surface(Color.WHITE, radius)
    )

    private fun surface(color: Int, radius: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun row(top: Int = 0) = LinearLayout.LayoutParams(MATCH, WRAP).apply {
        topMargin = dp(top)
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()

    private data class Shortcut(val name: String, val initial: String, val url: String, val tint: Int)

    private companion object {
        const val MATCH = LayoutParams.MATCH_PARENT
        const val WRAP = LayoutParams.WRAP_CONTENT
        val NIGHT = BrowserChrome.background
        val INK = 0xFFF5F4FF.toInt()
        val MUTED = 0xFFBBBBD4.toInt()
        val ACCENT = BrowserChrome.accent
    }
}
