package com.mgb.keyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.mgb.keyboard.typing.ReplaceCompactPlan
import com.mgb.keyboard.typing.ReplaceSlimPlan

/**
 * v0.79.0 (C2 of PLAN_Compact_Replace_UI): the pieces of the COMPACT Replace screen 1, drawn like docs/replace-compact-mock.html (right phone).
 * Only builds Views. ALL texts / counts come from typing/ReplaceCompactPlan.java (tested). Colours = JabraTokens (never the mock colours).
 * Sizes (dp, A0 / A9): radius 12 (pill 14), stroke 1, buttons and icon buttons 36, fields 44, row gap 6 (3 dp margin around each row), icon 18.
 * The CALLER (ReplacePanel.mainViewCompact) wraps everything in try / catch; any exception = the Clean look.
 * NOT tested on a phone (Kotlin not compiled here). Delete this file (+ ReplaceCompactPop.kt + the v0.79.0 hooks) = back to v0.78.0.
 */
object ReplaceCompact {
    private fun dp(ctx: android.content.Context, v: Int): Int = JabraTokens.dp(ctx, v)

    private fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams {
        val x = LinearLayout.LayoutParams(w, h, weight)
        x.setMargins(l, t, r, b)
        return x
    }

    private fun fb(host: JabraHost): (View) -> Unit = { v -> try { host.feedback(v) } catch (_: Throwable) { } }

    private fun shape(fill: Int, stroke: Int, radiusPx: Float, strokePx: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = radiusPx
        if (strokePx > 0) g.setStroke(strokePx, stroke)
        return g
    }

    /** Filled rounded shape that gets a little darker while pressed. */
    fun pressable(fill: Int, stroke: Int, radiusPx: Float, strokePx: Int, pressedFill: Int = com.mgb.keyboard.typing.LookColors.darken(fill, 0.14f)): StateListDrawable {
        val sl = StateListDrawable()
        sl.addState(intArrayOf(android.R.attr.state_pressed), shape(pressedFill, stroke, radiusPx, strokePx))
        sl.addState(intArrayOf(), shape(fill, stroke, radiusPx, strokePx))
        return sl
    }

    fun ink(p: JabraPrefs): Int = JabraTokens.cardText(p)
    fun dimInk(p: JabraPrefs): Int = JabraTokens.cardNote(p)
    /** Colour of small links (Field v, Undo, Copy): readable on dark and on light themes. */
    fun linkInk(p: JabraPrefs): Int = if (JabraTokens.isDark(p)) JabraTokens.ACCENT_SOFT else JabraTokens.ACCENT

    private fun boxed(ctx: android.content.Context, p: JabraPrefs): StateListDrawable =
        pressable(JabraTokens.cardFill(p, false), JabraTokens.cardStroke(p, false, false), dp(ctx, 12).toFloat(), dp(ctx, 1))

    private fun ghost(ctx: android.content.Context, p: JabraPrefs): StateListDrawable =
        pressable(Color.TRANSPARENT, Color.TRANSPARENT, dp(ctx, 12).toFloat(), 0, JabraTokens.withAlpha(JabraTokens.panelText(p), 0x22))

    /** An icon (CompactIcon) or, when it cannot be drawn, its text glyph. */
    private fun iconOrGlyph(ctx: android.content.Context, name: String, color: Int, sizeDp: Int = com.mgb.keyboard.typing.CompactIconData.sizeDp(name)): View {
        val iv = CompactIcon.view(ctx, name, color, sizeDp)
        if (iv != null) return iv
        val t = TextView(ctx)
        t.text = CompactIcon.glyph(name)
        t.textSize = 16f
        t.setTextColor(color)
        t.gravity = Gravity.CENTER
        t.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        return t
    }

    /**
     * 36 x 36 icon button (back, dots, history, swap, x ...). boxed = card look, false = quiet (inside a field / a list row).
     * rotate = 180f turns the back chevron into the "next" chevron. onClick gets the view (popovers anchor to it).
     */
    fun iconButton(
        ctx: android.content.Context, p: JabraPrefs, host: JabraHost, name: String, desc: String,
        boxed: Boolean = true, rotate: Float = 0f, wDp: Int = 36, hDp: Int = 36, onClick: (View) -> Unit
    ): View {
        val f = FrameLayout(ctx)
        val icon = iconOrGlyph(ctx, name, ink(p))
        if (rotate != 0f) icon.rotation = rotate
        val s = dp(ctx, com.mgb.keyboard.typing.CompactIconData.sizeDp(name))
        if (icon is TextView) f.addView(icon, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        else f.addView(icon, FrameLayout.LayoutParams(s, s, Gravity.CENTER))
        f.background = if (boxed) boxed(ctx, p) else ghost(ctx, p)
        f.contentDescription = desc
        f.isClickable = true
        val fe = fb(host)
        f.setOnClickListener { v -> fe(v); try { onClick(v) } catch (_: Throwable) { } }
        f.layoutParams = lp(dp(ctx, wDp), dp(ctx, hDp), 0f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        return f
    }

    // ------------------------------------------------------------------ row 1: [<] [project v] [Fix . N] [...]
    fun topBar(
        ctx: android.content.Context, p: JabraPrefs, host: JabraHost, project: String, fixCount: Int,
        onBack: () -> Unit, onProject: () -> Unit, onFix: () -> Unit, onDots: (View) -> Unit
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.addView(iconButton(ctx, p, host, "c_back", "Letters keyboard", boxed = false) { onBack() })

        val chip = LinearLayout(ctx)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(ctx, 10), 0, dp(ctx, 8), 0)
        chip.background = boxed(ctx, p)
        chip.addView(iconOrGlyph(ctx, "c_project", ink(p)).also { v -> v.layoutParams = lp(dp(ctx, 18), dp(ctx, 18)) })
        val nm = TextView(ctx)
        nm.text = ReplaceCompactPlan.projectChipText(project)
        nm.textSize = 14f
        nm.maxLines = 1
        nm.ellipsize = TextUtils.TruncateAt.END
        nm.setTextColor(if (project.isEmpty()) dimInk(p) else ink(p))
        nm.setPadding(dp(ctx, 8), 0, dp(ctx, 6), 0)
        chip.addView(nm, lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        chip.addView(iconOrGlyph(ctx, "c_caret", dimInk(p)).also { v -> v.layoutParams = lp(dp(ctx, 15), dp(ctx, 15)) })
        chip.contentDescription = if (project.isEmpty()) "Projects, none active" else "Project " + project
        chip.isClickable = true
        val fe = fb(host)
        chip.setOnClickListener { v -> fe(v); try { onProject() } catch (_: Throwable) { } }
        chip.layoutParams = lp(0, dp(ctx, 36), 1f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        r.addView(chip)

        if (ReplaceCompactPlan.fixVisible(project)) {
            val soft = ReplaceCompactPlan.fixIsSoft(fixCount)
            val fx = TextView(ctx)
            fx.text = ReplaceCompactPlan.fixChipText(fixCount)
            fx.textSize = 14f
            fx.gravity = Gravity.CENTER
            fx.maxLines = 1
            fx.setTypeface(fx.typeface, Typeface.BOLD)
            fx.setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0)
            val fill = if (soft) JabraTokens.ACCENT_SOFT else JabraTokens.ACCENT
            fx.background = pressable(fill, Color.TRANSPARENT, dp(ctx, 12).toFloat(), 0)
            fx.setTextColor(if (soft) JabraTokens.ON_ACCENT_SOFT else Color.WHITE)
            fx.contentDescription = "Fix with project" + (if (fixCount > 0) ", " + fixCount + " in the text" else "")
            fx.isClickable = true
            fx.setOnClickListener { v -> fe(v); try { onFix() } catch (_: Throwable) { } }
            fx.layoutParams = lp(LinearLayout.LayoutParams.WRAP_CONTENT, dp(ctx, 36), 0f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
            r.addView(fx)
        }
        r.addView(iconButton(ctx, p, host, "c_dots", "More", boxed = true) { v -> onDots(v) })
        r.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        return r
    }

    // ------------------------------------------------------------------ rows 2 / 3: FIND / WITH field (44 dp, own rounded card)
    fun fieldRow(
        ctx: android.content.Context, p: JabraPrefs, host: JabraHost, label: String, value: String, placeholder: String, shown: String,
        onTap: () -> Unit, right: List<View>
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(ctx, 12), 0, dp(ctx, 4), 0)
        r.background = shape(JabraTokens.cardFill(p, false), JabraTokens.cardStroke(p, false, false), dp(ctx, 12).toFloat(), dp(ctx, 1))
        val lb = TextView(ctx)
        lb.text = label.uppercase()
        lb.textSize = 10f
        lb.letterSpacing = 0.06f
        lb.setTextColor(dimInk(p))
        r.addView(lb, lp(dp(ctx, 34), LinearLayout.LayoutParams.WRAP_CONTENT))
        val vv = TextView(ctx)
        vv.textSize = 15f
        vv.maxLines = 1
        vv.ellipsize = TextUtils.TruncateAt.END
        vv.gravity = Gravity.CENTER_VERTICAL
        if (value.isEmpty()) { vv.text = placeholder; vv.setTextColor(dimInk(p)) } else { vv.text = shown; vv.setTextColor(ink(p)) }
        vv.isClickable = true
        val fe = fb(host)
        vv.setOnClickListener { v -> fe(v); try { onTap() } catch (_: Throwable) { } }
        r.addView(vv, lp(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        for (v in right) r.addView(v)
        r.minimumHeight = dp(ctx, ReplaceCompactPlan.H_FIELD)   // v0.82.0 (C5): a MINIMUM, so a big system font makes the row taller instead of cutting the text
        r.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 0f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        return r
    }

    /** The mode pill "Word . 2 v". Text from ReplaceCompactPlan.pillText; the number is bold and in the link colour. */
    fun pill(ctx: android.content.Context, p: JabraPrefs, host: JabraHost, text: String, desc: String, onClick: (View) -> Unit): View {
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER_VERTICAL
        box.setPadding(dp(ctx, 10), 0, dp(ctx, 6), 0)
        box.background = pressable(JabraTokens.withAlpha(JabraTokens.panelText(p), 0x14), JabraTokens.cardStroke(p, false, false), dp(ctx, 14).toFloat(), dp(ctx, 1))
        val t = TextView(ctx)
        val sp = SpannableString(text)
        try {
            val dot = text.indexOf('\u00B7')
            if (dot >= 0 && dot + 1 < text.length) {
                sp.setSpan(StyleSpan(Typeface.BOLD), dot, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sp.setSpan(ForegroundColorSpan(linkInk(p)), dot, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } catch (_: Throwable) { }
        t.text = sp
        t.textSize = 12f
        t.maxLines = 1
        t.setTextColor(ink(p))
        box.addView(t, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        box.addView(iconOrGlyph(ctx, "c_caret", dimInk(p)).also { v -> v.layoutParams = lp(dp(ctx, 15), dp(ctx, 15), 0f, dp(ctx, 2), 0, 0, 0) })
        box.contentDescription = desc
        box.isClickable = true
        val fe = fb(host)
        box.setOnClickListener { v -> fe(v); try { onClick(v) } catch (_: Throwable) { } }
        box.layoutParams = lp(LinearLayout.LayoutParams.WRAP_CONTENT, dp(ctx, 28), 0f, dp(ctx, 2), 0, dp(ctx, 4), 0)
        return box
    }

    // ------------------------------------------------------------------ row 4: [<] [3/12] [>] [This] [Rest] [Replace all . 12]
    fun actionBar(
        ctx: android.content.Context, p: JabraPrefs, host: JabraHost, plan: ReplaceSlimPlan.Step, allLabel: String, ask: Boolean, allColor: Int,
        onPrev: () -> Unit, onNext: () -> Unit, onCounter: () -> Unit, onRest: () -> Unit, onThis: () -> Unit, onAll: () -> Unit, styleAll: (Button) -> Unit
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        val on = plan.navEnabled
        val prev = iconButton(ctx, p, host, "c_back", "Previous match", boxed = true) { if (on) onPrev() }
        val next = iconButton(ctx, p, host, "c_back", "Next match", boxed = true, rotate = 180f) { if (on) onNext() }
        if (!on) { prev.alpha = 0.45f; next.alpha = 0.45f }
        r.addView(prev)
        val c = TextView(ctx)
        c.text = plan.counter.replace(" / ", "/")
        c.textSize = 13f
        c.gravity = Gravity.CENTER
        c.setTextColor(dimInk(p))
        c.contentDescription = "Match " + plan.counter
        if (on) { c.isClickable = true; c.setOnClickListener { v -> try { host.feedback(v) } catch (_: Throwable) { }; try { onCounter() } catch (_: Throwable) { } } }
        r.addView(c, lp(dp(ctx, 44), dp(ctx, 36)))
        r.addView(next)
        val one = ReplaceClean.button(ctx, p, host, "This", 36, 0f, 0) { onThis() }
        ReplaceClean.dim(one, on)
        r.addView(one)
        val rest = ReplaceClean.button(ctx, p, host, "Rest", 36, 0f, 0) { onRest() }
        ReplaceClean.dim(rest, on)
        r.addView(rest)
        val all = ReplaceClean.button(ctx, p, host, allLabel, 36, 1f, allColor, if (ask) 12f else 0f) { onAll() }
        if (!plan.allEnabled) all.alpha = 0.55f
        styleAll(all)   // long-press = peek (the panel's own code)
        r.addView(all)
        r.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        return r
    }

    // ------------------------------------------------------------------ row 5: status line + links
    private fun link(ctx: android.content.Context, p: JabraPrefs, host: JabraHost, label: String, desc: String, onClick: () -> Unit): TextView {
        val t = TextView(ctx)
        t.text = label
        t.textSize = 12f
        t.maxLines = 1
        t.gravity = Gravity.CENTER
        t.setTextColor(linkInk(p))
        t.setPadding(dp(ctx, 7), 0, dp(ctx, 7), 0)
        t.contentDescription = desc
        t.isClickable = true
        val fe = fb(host)
        t.setOnClickListener { v -> fe(v); try { onClick() } catch (_: Throwable) { } }
        t.layoutParams = lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT)
        return t
    }

    /** left = status text; scope link "Field v"; Undo (only when undo is possible); then Paste back (only after Copy) or Copy. */
    fun statusLine(
        ctx: android.content.Context, p: JabraPrefs, host: JabraHost, left: String, scopeLabel: String, onScope: () -> Unit,
        undoLabel: String?, onUndo: () -> Unit, rightLabel: String, onRight: () -> Unit
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        val t = TextView(ctx)
        t.text = left
        t.textSize = 12f
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        t.setTextColor(JabraTokens.note(p))   // the status line sits on the panel background, not on a card
        t.setPadding(dp(ctx, 6), 0, dp(ctx, 4), 0)
        r.addView(t, lp(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        r.addView(link(ctx, p, host, scopeLabel + " \u25BE", "Scope: " + scopeLabel, onScope))
        if (undoLabel != null) r.addView(link(ctx, p, host, "\u21B6 " + undoLabel, "Undo", onUndo))
        r.addView(link(ctx, p, host, rightLabel, rightLabel, onRight))
        r.minimumHeight = dp(ctx, ReplaceCompactPlan.H_STATUS)   // v0.82.0 (C5): minimum, grows with a big font
        r.layoutParams = lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 0f, 0, dp(ctx, 1), 0, 0)
        return r
    }
}
