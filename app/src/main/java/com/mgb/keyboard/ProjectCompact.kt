package com.mgb.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.mgb.keyboard.typing.CompactIconData
import com.mgb.keyboard.typing.ReplaceCompactPlan

/**
 * v0.80.0 (C3) + v0.81.0 (C4) of PLAN_Compact_Replace_UI: the View pieces of the COMPACT Project screens
 * (screen 2 = terms / keep as is, screen 3 = project switcher), drawn like docs/replace-compact-mock.html (right phones).
 * Only builds Views. ALL texts / counts come from typing/ReplaceCompactPlan.java (tested). Colours = JabraTokens (never the mock colours).
 * The orchestration (which row, which state) is ProjectUi.buildCompact (ProjectView.kt); the popovers are ReplaceCompactPop.
 * Sizes (dp): radius 12 (term row 10), stroke 1, buttons / icon buttons 36, fields min 44, term row 38, row gap 6 (3 dp margin around each row).
 * Every function that can fail is called inside the try / catch of ProjectUi.build (any exception = the old Project screen).
 * NOT tested on a phone (Kotlin not compiled here). Delete this file + the v0.80.0 hooks in ProjectView.kt = back to v0.79.0.
 */
object ProjectCompact {
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(ctx: Context, v: Int): Int = JabraTokens.dp(ctx, v)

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

    private fun cardBg(ctx: Context, p: JabraPrefs, rDp: Int = 12, edge: Int = 0): GradientDrawable =
        shape(JabraTokens.cardFill(p, false), if (edge != 0) edge else JabraTokens.cardStroke(p, false, false), dp(ctx, rDp).toFloat(), dp(ctx, 1))

    /** An icon (CompactIcon) or, when it cannot be drawn, its text glyph. The returned view has no layout params of its own that matter: the caller sets them. */
    private fun icon(ctx: Context, name: String, color: Int, sizeDp: Int = CompactIconData.sizeDp(name)): View {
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

    // ------------------------------------------------------------------ row 1 (screens 2 + 3): [<] [project icon  name  v] [dots]
    /** dots = null: no dots button (the switcher has none). The chip is weight 1. */
    fun header(
        ctx: Context, p: JabraPrefs, host: JabraHost, project: String, backDesc: String,
        onBack: () -> Unit, onProject: () -> Unit, onDots: ((View) -> Unit)?
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.addView(ReplaceCompact.iconButton(ctx, p, host, "c_back", backDesc, boxed = false) { onBack() })

        val chip = LinearLayout(ctx)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        chip.setPadding(dp(ctx, 10), 0, dp(ctx, 8), 0)
        chip.background = ReplaceCompact.pressable(JabraTokens.cardFill(p, false), JabraTokens.cardStroke(p, false, false), dp(ctx, 12).toFloat(), dp(ctx, 1))
        chip.addView(icon(ctx, "c_project", ReplaceCompact.ink(p)).also { v -> v.layoutParams = lp(dp(ctx, 18), dp(ctx, 18)) })
        val nm = TextView(ctx)
        nm.text = ReplaceCompactPlan.projectChipText(project)
        nm.textSize = 14f
        nm.maxLines = 1
        nm.ellipsize = TextUtils.TruncateAt.END
        nm.setTextColor(if (project.trim().isEmpty()) ReplaceCompact.dimInk(p) else ReplaceCompact.ink(p))
        nm.setPadding(dp(ctx, 8), 0, dp(ctx, 6), 0)
        chip.addView(nm, lp(0, WRAP, 1f))
        chip.addView(icon(ctx, "c_caret", ReplaceCompact.dimInk(p)).also { v -> v.layoutParams = lp(dp(ctx, 15), dp(ctx, 15)) })
        chip.contentDescription = if (project.trim().isEmpty()) "Projects, none active" else "Project " + project + ", tap to switch"
        chip.isClickable = true
        val fe = fb(host)
        chip.setOnClickListener { v -> fe(v); try { onProject() } catch (_: Throwable) { } }
        chip.layoutParams = lp(0, dp(ctx, ReplaceCompactPlan.H_BAR), 1f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        r.addView(chip)

        if (onDots != null) r.addView(ReplaceCompact.iconButton(ctx, p, host, "c_dots", "More", boxed = true) { v -> onDots(v) })
        r.layoutParams = lp(MATCH, WRAP)
        return r
    }

    // ------------------------------------------------------------------ row 2 (screen 2): [Terms 10 | Keep as is 0]  [search]
    fun segRow(
        ctx: Context, p: JabraPrefs, host: JabraHost, nTerms: Int, nKeep: Int, tab: Int, searchOn: Boolean,
        onTab: (Int) -> Unit, onSearch: () -> Unit
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL

        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(ctx, 2), dp(ctx, 2), dp(ctx, 2), dp(ctx, 2))
        bar.background = shape(Color.TRANSPARENT, JabraTokens.cardStroke(p, false, false), dp(ctx, 12).toFloat(), dp(ctx, 1))
        bar.addView(seg(ctx, p, host, "Terms", nTerms, tab == 1) { onTab(1) })
        bar.addView(seg(ctx, p, host, "Keep as is", nKeep, tab == 2) { onTab(2) })
        bar.layoutParams = lp(0, dp(ctx, ReplaceCompactPlan.H_BAR), 1f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        r.addView(bar)

        val sb = ReplaceCompact.iconButton(ctx, p, host, "c_search", if (searchOn) "Close search" else "Search terms", boxed = true) { onSearch() }
        if (searchOn) sb.background = ReplaceCompact.pressable(JabraTokens.ACCENT_SOFT, Color.TRANSPARENT, dp(ctx, 12).toFloat(), 0)
        r.addView(sb)
        r.layoutParams = lp(MATCH, WRAP)
        return r
    }

    private fun seg(ctx: Context, p: JabraPrefs, host: JabraHost, name: String, n: Int, on: Boolean, click: () -> Unit): TextView {
        val t = TextView(ctx)
        val sb = SpannableStringBuilder(name + "  " + n)
        sb.setSpan(android.text.style.RelativeSizeSpan(0.85f), name.length + 2, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        t.text = sb
        t.textSize = 14f
        t.gravity = Gravity.CENTER
        t.maxLines = 1
        t.isClickable = true
        if (on) {
            t.background = shape(JabraTokens.ACCENT_SOFT, Color.TRANSPARENT, dp(ctx, 10).toFloat(), 0)
            t.setTextColor(JabraTokens.ON_ACCENT_SOFT)
            t.setTypeface(t.typeface, Typeface.BOLD)
        } else {
            t.background = null
            t.setTextColor(ReplaceCompact.dimInk(p))
        }
        t.contentDescription = name + ", " + n + (if (on) ", selected" else "")
        val fe = fb(host)
        t.setOnClickListener { v -> fe(v); try { click() } catch (_: Throwable) { } }
        t.layoutParams = lp(0, MATCH, 1f)
        return t
    }

    // ------------------------------------------------------------------ search box (A4c), 40 dp, x closes
    fun searchBox(ctx: Context, p: JabraPrefs, host: JabraHost, query: String, onTap: () -> Unit, onClose: () -> Unit): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(ctx, 12), 0, dp(ctx, 2), 0)
        r.background = cardBg(ctx, p)
        r.addView(icon(ctx, "c_search", ReplaceCompact.dimInk(p)).also { v -> v.layoutParams = lp(dp(ctx, 18), dp(ctx, 18)) })
        val v = TextView(ctx)
        v.textSize = 15f
        v.maxLines = 1
        v.ellipsize = TextUtils.TruncateAt.END
        v.gravity = Gravity.CENTER_VERTICAL
        v.setPadding(dp(ctx, 8), 0, dp(ctx, 4), 0)
        if (query.isEmpty()) { v.text = "Search terms"; v.setTextColor(ReplaceCompact.dimInk(p)) } else { v.text = query; v.setTextColor(ReplaceCompact.ink(p)) }
        v.isClickable = true
        val fe = fb(host)
        v.setOnClickListener { x -> fe(x); try { onTap() } catch (_: Throwable) { } }
        r.addView(v, lp(0, MATCH, 1f))
        r.addView(ReplaceCompact.iconButton(ctx, p, host, "c_x", "Close search", boxed = false) { onClose() })
        r.minimumHeight = dp(ctx, 40)
        r.layoutParams = lp(MATCH, WRAP, 0f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        return r
    }

    // ------------------------------------------------------------------ row 3 (screen 2): add row. one line input + [+] inside the field
    /**
     * value = what was typed (code 15 / 14). Tap on the text = open the typing keyboard (onTap). [+] = add (onPlus); while a term is edited the button reads "Save".
     * onClear != null = a small x clears the box / cancels the edit. Height is a MINIMUM of 44 dp (large font grows it).
     */
    fun addRow(
        ctx: Context, p: JabraPrefs, host: JabraHost, placeholder: String, value: String, editing: Boolean, accent: Int,
        onTap: () -> Unit, onPlus: () -> Unit, onClear: (() -> Unit)?
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(ctx, 12), 0, dp(ctx, 4), 0)
        r.background = cardBg(ctx, p, 12, if (editing) accent else 0)
        val v = TextView(ctx)
        v.textSize = 15f
        v.maxLines = 1
        v.ellipsize = TextUtils.TruncateAt.END
        v.gravity = Gravity.CENTER_VERTICAL
        if (value.isEmpty()) { v.text = placeholder; v.setTextColor(ReplaceCompact.dimInk(p)) } else { v.text = value; v.setTextColor(ReplaceCompact.ink(p)) }
        v.contentDescription = placeholder
        v.isClickable = true
        val fe = fb(host)
        v.setOnClickListener { x -> fe(x); try { onTap() } catch (_: Throwable) { } }
        r.addView(v, lp(0, MATCH, 1f))
        if (onClear != null) r.addView(ReplaceCompact.iconButton(ctx, p, host, "c_x", "Clear the box", boxed = false) { onClear() })

        val plus = FrameLayout(ctx)
        plus.background = ReplaceCompact.pressable(accent, Color.TRANSPARENT, dp(ctx, 12).toFloat(), 0)
        if (editing) {
            val t = TextView(ctx)
            t.text = "Save"
            t.textSize = 14f
            t.setTypeface(t.typeface, Typeface.BOLD)
            t.setTextColor(Color.WHITE)
            t.gravity = Gravity.CENTER
            t.setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0)
            plus.addView(t, FrameLayout.LayoutParams(WRAP, MATCH))
        } else {
            val ic = icon(ctx, "c_plus", Color.WHITE)
            if (ic is TextView) plus.addView(ic, FrameLayout.LayoutParams(MATCH, MATCH))
            else plus.addView(ic, FrameLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18), Gravity.CENTER))
        }
        plus.contentDescription = if (editing) "Save the term" else "Add"
        plus.isClickable = true
        plus.setOnClickListener { x -> fe(x); try { onPlus() } catch (_: Throwable) { } }
        plus.layoutParams = lp(if (editing) WRAP else dp(ctx, 40), dp(ctx, ReplaceCompactPlan.H_BAR), 0f, dp(ctx, 2), dp(ctx, 4), dp(ctx, 2), dp(ctx, 4))
        r.addView(plus)

        r.minimumHeight = dp(ctx, ReplaceCompactPlan.H_FIELD)
        r.layoutParams = lp(MATCH, WRAP, 0f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        return r
    }

    /** One small grey (or red) note line. Shown only while typing / editing / a message waits (ReplaceCompactPlan.showAddHint). */
    fun note(ctx: Context, p: JabraPrefs, text: String, problemInk: Int = 0): View {
        val t = TextView(ctx)
        t.text = text
        t.textSize = 12f
        t.maxLines = 2
        t.ellipsize = TextUtils.TruncateAt.END
        t.setTextColor(if (problemInk != 0) problemInk else JabraTokens.note(p))
        t.setPadding(dp(ctx, 10), dp(ctx, 1), dp(ctx, 10), dp(ctx, 1))
        t.layoutParams = lp(MATCH, WRAP, 0f, 0, 0, 0, dp(ctx, 2))
        return t
    }

    // ------------------------------------------------------------------ term rows (A4b), one line, 38 dp, radius 10
    /**
     * [wrong] [+n] [->] [right bold] [badge] [x]. The wrong part is a wrap-width TextView with maxWidth = 55 % of the row (WRONG_SHARE_PCT), the right part takes the rest,
     * so the right form is never cut before the wrong form reached 55 % (decided by the plan, to be judged on the phone: the alternative is ellipsize MIDDLE).
     * inText > 0 = small yellow badge with the number (the old "N in text" badge, shortened). armed = the x shows "Delete?" (second tap deletes).
     */
    fun termRow(
        ctx: Context, p: JabraPrefs, host: JabraHost, term: ReplaceCompactPlan.Term, inText: Int, hitFill: Int, hitInk: Int,
        editing: Boolean, accent: Int, armed: Boolean, redFill: Int, onTap: () -> Unit, onX: () -> Unit
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(ctx, 10), 0, dp(ctx, 2), 0)
        r.background = if (editing) shape(JabraTokens.rowPicked(p), accent, dp(ctx, 10).toFloat(), dp(ctx, 1)) else cardBg(ctx, p, 10)
        val fe = fb(host)

        val avail = try { ctx.resources.displayMetrics.widthPixels } catch (_: Throwable) { dp(ctx, 360) }
        val inner = Math.max(dp(ctx, 120), avail - dp(ctx, 5 * 2 + 3 * 2 + 10 + 2 + 36 + 6))
        val line = LinearLayout(ctx)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.isClickable = true
        line.contentDescription = term.plain()
        line.setOnClickListener { v -> fe(v); try { onTap() } catch (_: Throwable) { } }

        val wrongTv = TextView(ctx)
        val ws = SpannableStringBuilder(term.wrong)
        if (term.more.isNotEmpty()) {
            val s = ws.length
            ws.append(term.more)
            ws.setSpan(ForegroundColorSpan(ReplaceCompact.dimInk(p)), s, ws.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        wrongTv.text = ws
        wrongTv.textSize = 14f
        wrongTv.maxLines = 1
        wrongTv.ellipsize = TextUtils.TruncateAt.END
        wrongTv.setTextColor(ReplaceCompact.ink(p))
        wrongTv.maxWidth = inner * ReplaceCompactPlan.WRONG_SHARE_PCT / 100
        line.addView(wrongTv, lp(WRAP, WRAP))

        val arrow = TextView(ctx)
        arrow.text = ReplaceCompactPlan.ARROW
        arrow.textSize = 13f
        arrow.maxLines = 1
        arrow.setTextColor(ReplaceCompact.dimInk(p))
        line.addView(arrow, lp(WRAP, WRAP))

        val rightTv = TextView(ctx)
        rightTv.text = term.right
        rightTv.textSize = 14f
        rightTv.maxLines = 1
        rightTv.ellipsize = TextUtils.TruncateAt.END
        rightTv.setTypeface(rightTv.typeface, Typeface.BOLD)
        rightTv.setTextColor(ReplaceCompact.ink(p))
        line.addView(rightTv, lp(0, WRAP, 1f))
        r.addView(line, lp(0, MATCH, 1f))

        if (inText > 0) {
            val bt = TextView(ctx)
            bt.text = inText.toString()
            bt.textSize = 11f
            bt.maxLines = 1
            bt.setTypeface(bt.typeface, Typeface.BOLD)
            bt.setTextColor(hitInk)
            bt.gravity = Gravity.CENTER
            bt.contentDescription = inText.toString() + " in text"
            bt.background = shape(hitFill, Color.TRANSPARENT, dp(ctx, 9).toFloat(), 0)
            bt.setPadding(dp(ctx, 7), dp(ctx, 1), dp(ctx, 7), dp(ctx, 1))
            r.addView(bt, lp(WRAP, WRAP, 0f, dp(ctx, 4), 0, dp(ctx, 2), 0))
        }

        if (armed) {
            val d = TextView(ctx)
            d.text = "Delete?"
            d.textSize = 13f
            d.setTypeface(d.typeface, Typeface.BOLD)
            d.setTextColor(Color.WHITE)
            d.gravity = Gravity.CENTER
            d.setPadding(dp(ctx, 10), 0, dp(ctx, 10), 0)
            d.background = shape(redFill, Color.TRANSPARENT, dp(ctx, 9).toFloat(), 0)
            d.contentDescription = "Delete term " + term.right + ", tap to confirm"
            d.isClickable = true
            d.setOnClickListener { v -> fe(v); try { onX() } catch (_: Throwable) { } }
            r.addView(d, lp(WRAP, dp(ctx, 30), 0f, dp(ctx, 2), 0, dp(ctx, 4), 0))
        } else {
            r.addView(ReplaceCompact.iconButton(ctx, p, host, "c_x", "Delete term " + term.right, boxed = false, wDp = 36, hDp = 36) { onX() }.also { v ->
                v.layoutParams = lp(dp(ctx, 36), dp(ctx, 36))
            })
        }
        r.minimumHeight = dp(ctx, ReplaceCompactPlan.H_TERM)
        r.layoutParams = lp(MATCH, WRAP, 0f, dp(ctx, 3), 0, dp(ctx, 3), dp(ctx, ReplaceCompactPlan.H_TERM_GAP))
        return r
    }

    /** Keep as is row: one line name + x (removes at once, as before). */
    fun keepRow(ctx: Context, p: JabraPrefs, host: JabraHost, name: String, onX: () -> Unit): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(ctx, 10), 0, dp(ctx, 2), 0)
        r.background = cardBg(ctx, p, 10)
        val t = TextView(ctx)
        t.text = name
        t.textSize = 14f
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        t.setTypeface(t.typeface, Typeface.BOLD)
        t.setTextColor(ReplaceCompact.ink(p))
        r.addView(t, lp(0, WRAP, 1f))
        r.addView(ReplaceCompact.iconButton(ctx, p, host, "c_x", "Remove " + name, boxed = false) { onX() }.also { v -> v.layoutParams = lp(dp(ctx, 36), dp(ctx, 36)) })
        r.minimumHeight = dp(ctx, ReplaceCompactPlan.H_TERM)
        r.layoutParams = lp(MATCH, WRAP, 0f, dp(ctx, 3), 0, dp(ctx, 3), dp(ctx, ReplaceCompactPlan.H_TERM_GAP))
        return r
    }

    fun empty(ctx: Context, p: JabraPrefs, text: String): View {
        val e = TextView(ctx)
        e.text = text
        e.textSize = 14f
        e.gravity = Gravity.CENTER
        e.setTextColor(ReplaceCompact.dimInk(p))
        e.setPadding(dp(ctx, 8), dp(ctx, 16), dp(ctx, 8), dp(ctx, 16))
        e.layoutParams = lp(MATCH, WRAP)
        return e
    }

    // ------------------------------------------------------------------ screen 2 status line (tap = the field preview opens / closes)
    fun statusLine(ctx: Context, p: JabraPrefs, host: JabraHost, text: String, expandable: Boolean, expanded: Boolean, onTap: () -> Unit): View {
        val t = TextView(ctx)
        t.text = if (expandable) text + (if (expanded) "  \u25B4" else "  \u25BE") else text
        t.textSize = 12f
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        t.gravity = Gravity.CENTER_VERTICAL
        t.setTextColor(JabraTokens.note(p))
        t.setPadding(dp(ctx, 10), 0, dp(ctx, 8), 0)
        t.contentDescription = text + (if (expandable) (if (expanded) ". Tap to hide the field text" else ". Tap to show the field text") else "")
        if (expandable) {
            t.isClickable = true
            val fe = fb(host)
            t.setOnClickListener { v -> fe(v); try { onTap() } catch (_: Throwable) { } }
        }
        t.minimumHeight = dp(ctx, ReplaceCompactPlan.H_STATUS)
        t.layoutParams = lp(MATCH, WRAP, 0f, 0, dp(ctx, 1), 0, 0)
        return t
    }

    // ------------------------------------------------------------------ screen 3: the project switcher (A5)
    /** One row = radio dot | name | "10 terms" | dots. Tap = switch, hold or dots = row menu (the caller shows the popover). */
    fun projectRow(
        ctx: Context, p: JabraPrefs, host: JabraHost, name: String, termsText: String, active: Boolean,
        onPick: () -> Unit, onMenu: (View) -> Unit
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(ctx, 10), 0, dp(ctx, 2), 0)
        r.background = ReplaceCompact.pressable(Color.TRANSPARENT, Color.TRANSPARENT, dp(ctx, 10).toFloat(), 0, JabraTokens.withAlpha(ReplaceCompact.ink(p), 0x22))
        val dot = View(ctx)
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(if (active) JabraTokens.ACCENT else Color.TRANSPARENT)
        g.setStroke(dp(ctx, 2).coerceAtLeast(2), if (active) JabraTokens.ACCENT else JabraTokens.withAlpha(ReplaceCompact.ink(p), 0x80))
        dot.background = g
        r.addView(dot, lp(dp(ctx, 14), dp(ctx, 14), 0f, 0, 0, dp(ctx, 10), 0))
        val nm = TextView(ctx)
        nm.text = name
        nm.textSize = 15f
        nm.maxLines = 1
        nm.ellipsize = TextUtils.TruncateAt.END
        nm.setTextColor(ReplaceCompact.ink(p))
        if (active) nm.setTypeface(nm.typeface, Typeface.BOLD)
        r.addView(nm, lp(0, WRAP, 1f))
        val cnt = TextView(ctx)
        cnt.text = termsText
        cnt.textSize = 12f
        cnt.maxLines = 1
        cnt.setTextColor(ReplaceCompact.dimInk(p))
        cnt.setPadding(dp(ctx, 6), 0, 0, 0)
        r.addView(cnt, lp(WRAP, WRAP))
        val dots = ReplaceCompact.iconButton(ctx, p, host, "c_dotsv", "Menu of " + name, boxed = false) { v -> onMenu(v) }
        dots.layoutParams = lp(dp(ctx, 36), dp(ctx, 36))
        r.addView(dots)
        r.contentDescription = name + ", " + termsText + (if (active) ", active" else "")
        r.isClickable = true
        val fe = fb(host)
        r.setOnClickListener { v -> fe(v); try { onPick() } catch (_: Throwable) { } }
        r.setOnLongClickListener { v -> fe(v); try { onMenu(v) } catch (_: Throwable) { }; true }
        r.minimumHeight = dp(ctx, 44)
        r.layoutParams = lp(MATCH, WRAP)
        return r
    }

    /** The card around the project rows (cardFill, 12 dp, padding 6). */
    fun projectCard(ctx: Context, p: JabraPrefs): LinearLayout {
        val c = LinearLayout(ctx)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(ctx, 6), dp(ctx, 6), dp(ctx, 6), dp(ctx, 6))
        c.background = cardBg(ctx, p)
        c.layoutParams = lp(MATCH, WRAP, 0f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        return c
    }

    /** [+ New project] [No project]: two 36 dp buttons, weight 1 each. ghost = quiet text button. */
    fun bottomRow(
        ctx: Context, p: JabraPrefs, host: JabraHost, newLabel: String, showNone: Boolean, onNew: () -> Unit, onNone: () -> Unit
    ): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        val fe = fb(host)

        val nb = LinearLayout(ctx)
        nb.orientation = LinearLayout.HORIZONTAL
        nb.gravity = Gravity.CENTER
        nb.setPadding(dp(ctx, 8), 0, dp(ctx, 8), 0)
        nb.background = ReplaceCompact.pressable(JabraTokens.cardFill(p, false), JabraTokens.cardStroke(p, false, false), dp(ctx, 12).toFloat(), dp(ctx, 1))
        nb.addView(icon(ctx, "c_plus", ReplaceCompact.ink(p)).also { v -> v.layoutParams = lp(dp(ctx, 18), dp(ctx, 18)) })
        val nt = TextView(ctx)
        nt.text = newLabel
        nt.textSize = 14f
        nt.maxLines = 1
        nt.ellipsize = TextUtils.TruncateAt.END
        nt.setTextColor(ReplaceCompact.ink(p))
        nt.setPadding(dp(ctx, 6), 0, 0, 0)
        nb.addView(nt, lp(WRAP, WRAP))
        nb.contentDescription = newLabel
        nb.isClickable = true
        nb.setOnClickListener { v -> fe(v); try { onNew() } catch (_: Throwable) { } }
        nb.layoutParams = lp(0, dp(ctx, ReplaceCompactPlan.H_BAR), 1f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        r.addView(nb)

        if (showNone) {
            val g = TextView(ctx)
            g.text = ReplaceCompactPlan.projectChipText("")
            g.textSize = 14f
            g.gravity = Gravity.CENTER
            g.maxLines = 1
            g.setTextColor(ReplaceCompact.dimInk(p))
            g.background = ReplaceCompact.pressable(Color.TRANSPARENT, Color.TRANSPARENT, dp(ctx, 12).toFloat(), 0, JabraTokens.withAlpha(ReplaceCompact.ink(p), 0x22))
            g.contentDescription = "No project"
            g.isClickable = true
            g.setOnClickListener { v -> fe(v); try { onNone() } catch (_: Throwable) { } }
            g.layoutParams = lp(0, dp(ctx, ReplaceCompactPlan.H_BAR), 1f, dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
            r.addView(g)
        }
        r.layoutParams = lp(MATCH, WRAP)
        return r
    }
}
