package com.johancarrion.instaladorpwa

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable

internal object BrowserChrome {
    val background = 0xFF101920.toInt()
    val surface = 0xFF18262E.toInt()
    val card = 0xFF21343D.toInt()
    val text = 0xFFF1F6F7.toInt()
    val secondary = 0xFFAAC0C6.toInt()
    val accent = 0xFF8AE2CE.toInt()

    fun shape(context: Context, color: Int, radius: Int) = GradientDrawable().apply {
        cornerRadius = radius * context.resources.displayMetrics.density
        setColor(color)
    }

    fun button(context: Context, color: Int, radius: Int) = RippleDrawable(
        ColorStateList.valueOf(0x328AE2CE), shape(context, color, radius), shape(context, Color.WHITE, radius)
    )
}
