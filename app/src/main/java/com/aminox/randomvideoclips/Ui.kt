package com.aminox.randomvideoclips

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable

object Palette {
    val bg = Color.parseColor("#0D1016")
    val card = Color.parseColor("#161A23")
    val field = Color.parseColor("#0F1219")
    val stroke = Color.parseColor("#262C39")
    val text = Color.parseColor("#E9ECF3")
    val muted = Color.parseColor("#8B94A8")
    val accent = Color.parseColor("#6C8CFF")
    val accent2 = Color.parseColor("#9A6CFF")
    val ok = Color.parseColor("#3DD68C")
    val warn = Color.parseColor("#FFB454")
    val err = Color.parseColor("#FF6B6B")
}

internal fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

internal fun Context.dpf(v: Int): Float = v * resources.displayMetrics.density

internal fun Context.rounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable {
    val d = GradientDrawable()
    d.shape = GradientDrawable.RECTANGLE
    d.cornerRadius = dpf(radiusDp)
    d.setColor(color)
    if (strokeColor != null) d.setStroke(dp(1), strokeColor)
    return d
}

internal fun Context.gradient(c1: Int, c2: Int, radiusDp: Int): GradientDrawable {
    val d = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2))
    d.cornerRadius = dpf(radiusDp)
    return d
}

internal fun ripple(content: Drawable): Drawable =
    RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null)
