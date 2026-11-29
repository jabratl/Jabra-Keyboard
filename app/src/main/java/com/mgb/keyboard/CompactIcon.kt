package com.mgb.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.widget.ImageView
import com.mgb.keyboard.typing.CompactIconData
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * v0.78.0 (C1 of PLAN_Compact_Replace_UI, PART D): the 10 compact icons (c_project c_history c_search c_swap c_plus c_dots c_dotsv c_x c_back c_caret).
 * The path text comes from typing/CompactIconData.java (tested on the computer). This file only turns that text into an android.graphics.Path
 * with its OWN small SVG reader (moveTo / lineTo / arcTo), so there is NO dependency on androidx PathParser (plan R2).
 * 24 x 24 grid, stroke 1.8, round caps + joins, colour = the colour you pass (the text colour of the host button). The two dots icons are filled.
 * Every function never throws. If an icon cannot be built, canDraw() is false and the caller uses glyph(name) as text.
 * NOT tested on a phone (Kotlin not compiled here). Delete this file = back to v0.77.0.
 */
object CompactIcon {
    private val cache = HashMap<String, Path>()

    /** Text fallback when the path cannot be built. */
    fun glyph(name: String): String = when (name) {
        "c_project" -> "\u25A4"
        "c_history" -> "\u21BA"
        "c_search" -> "\u2315"
        "c_swap" -> "\u21C4"
        "c_plus" -> "+"
        "c_dots" -> "\u22EF"
        "c_dotsv" -> "\u22EE"
        "c_x" -> "\u2715"
        "c_back" -> "\u2039"
        "c_caret" -> "\u25BE"
        else -> ""
    }

    fun canDraw(name: String): Boolean = pathOf(name) != null

    private fun pathOf(name: String): Path? {
        try {
            val hit = cache[name]
            if (hit != null) return hit
            val d = CompactIconData.path(name)
            if (d.isEmpty()) return null
            val p = build(d) ?: return null
            cache[name] = p
            return p
        } catch (_: Throwable) { return null }
    }

    /** SVG path data (M L H V A Z, absolute / relative) -> Path. Arcs: circles only (rx == ry, no rotation), which is all the 10 icons use. */
    private fun build(d: String): Path? {
        val cmds = CompactIconData.parse(d) ?: return null
        val path = Path()
        var cx = 0f
        var cy = 0f
        var sx = 0f
        var sy = 0f
        for (c in cmds) {
            val k = c[0] as Char
            val a = c[1] as FloatArray
            val rel = Character.isLowerCase(k)
            when (Character.toUpperCase(k)) {
                'M' -> {
                    val x = if (rel) cx + a[0] else a[0]
                    val y = if (rel) cy + a[1] else a[1]
                    path.moveTo(x, y); cx = x; cy = y; sx = x; sy = y
                }
                'L' -> {
                    val x = if (rel) cx + a[0] else a[0]
                    val y = if (rel) cy + a[1] else a[1]
                    path.lineTo(x, y); cx = x; cy = y
                }
                'H' -> { val x = if (rel) cx + a[0] else a[0]; path.lineTo(x, cy); cx = x }
                'V' -> { val y = if (rel) cy + a[0] else a[0]; path.lineTo(cx, y); cy = y }
                'A' -> {
                    val x2 = if (rel) cx + a[5] else a[5]
                    val y2 = if (rel) cy + a[6] else a[6]
                    arc(path, cx, cy, a[0], a[3] != 0f, a[4] != 0f, x2, y2)
                    cx = x2; cy = y2
                }
                'Z' -> { path.close(); cx = sx; cy = sy }
                else -> return null
            }
        }
        return path
    }

    /** SVG endpoint arc -> centre form -> Path.arcTo (circle of radius r). */
    private fun arc(path: Path, x1: Float, y1: Float, r0: Float, large: Boolean, sweepFlag: Boolean, x2: Float, y2: Float) {
        var r = r0
        val dx = (x1 - x2) / 2f
        val dy = (y1 - y2) / 2f
        val d2 = dx * dx + dy * dy
        if (d2 <= 0f || r <= 0f) { path.lineTo(x2, y2); return }
        val lam = d2 / (r * r)
        if (lam > 1f) r *= sqrt(lam)
        val sign = if (large == sweepFlag) -1f else 1f
        val num = r * r * r * r - r * r * d2
        val den = r * r * d2
        val coef = sign * sqrt(if (den <= 0f) 0f else Math.max(0f, num / den))
        val cxp = coef * dy
        val cyp = -coef * dx
        val cx = cxp + (x1 + x2) / 2f
        val cy = cyp + (y1 + y2) / 2f
        val st = atan2((dy - cyp) / r, (dx - cxp) / r)
        val en = atan2((-dy - cyp) / r, (-dx - cxp) / r)
        var sw = en - st
        if (!sweepFlag && sw > 0f) sw -= (2.0 * PI).toFloat()
        if (sweepFlag && sw < 0f) sw += (2.0 * PI).toFloat()
        path.arcTo(RectF(cx - r, cy - r, cx + r, cy + r), Math.toDegrees(st.toDouble()).toFloat(), Math.toDegrees(sw.toDouble()).toFloat(), false)
    }

    /** One icon scaled to the drawable bounds (24 grid). */
    class IconDrawable(private val name: String, private val color: Int) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val size = 24

        override fun draw(c: Canvas) {
            try {
                val p = pathOf(name) ?: return
                val bw = bounds.width().toFloat()
                val bh = bounds.height().toFloat()
                if (bw <= 0f || bh <= 0f) return
                val s = Math.min(bw, bh) / size
                c.save()
                c.translate(bounds.left + (bw - size * s) / 2f, bounds.top + (bh - size * s) / 2f)
                c.scale(s, s)
                paint.color = color
                if (CompactIconData.filled(name)) {
                    paint.style = Paint.Style.FILL
                } else {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = CompactIconData.STROKE
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeJoin = Paint.Join.ROUND
                }
                c.drawPath(p, paint)
                c.restore()
            } catch (_: Throwable) { }
        }

        override fun setAlpha(alpha: Int) { }
        override fun setColorFilter(cf: ColorFilter?) { }
        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** An ImageView with the icon at its default size (18 dp, caret 15 dp). Returns null when the icon cannot be drawn (use glyph). */
    fun view(ctx: Context, name: String, color: Int, sizeDp: Int = CompactIconData.sizeDp(name)): ImageView? {
        return try {
            if (!canDraw(name)) return null
            val iv = ImageView(ctx)
            iv.setImageDrawable(IconDrawable(name, color))
            iv.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val s = JabraTokens.dp(ctx, sizeDp)
            iv.layoutParams = android.widget.LinearLayout.LayoutParams(s, s)
            iv
        } catch (_: Throwable) { null }
    }
}
