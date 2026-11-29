package com.mgb.keyboard

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import com.mgb.keyboard.typing.RecentPairs
import com.mgb.keyboard.typing.ReplaceCompactPlan
import com.mgb.keyboard.typing.ReplaceEngine
import com.mgb.keyboard.typing.ReplaceOpts

/**
 * v0.79.0 (C2 of PLAN_Compact_Replace_UI): the popovers of the compact Replace screen: Options (A2), Recent (A3), dots menu (A6).
 * One PopupWindow at a time (touchable, not focusable, tap outside closes = same window pattern as ClipPopover / PeekPopup).
 * The rows come from the tested models (ReplaceOpts.sections, ReplaceCompactPlan.recentLabels); ids and toggling are the OLD ones (the caller passes the handlers).
 * A content builder returns Live: .view goes into show(), .redraw() rebuilds the rows in place after a tap (the popover stays open).
 * show() returns false on ANY problem; the caller then simply has no popover (nothing else is lost: the Clean look is one switch away).
 * NOT tested on a phone (Kotlin not compiled here).
 */
object ReplaceCompactPop {
    const val K_OPTIONS = 1
    const val K_RECENT = 2
    const val K_MENU = 3

    private var pw: PopupWindow? = null
    private var closedAt = 0L
    private var closeCb: (() -> Unit)? = null

    class Live(val view: View, val redraw: () -> Unit)
    class Row(val label: String, val tick: Boolean?, val danger: Boolean = false, val onClick: () -> Unit)

    fun isOpen(): Boolean = try { pw?.isShowing == true } catch (_: Throwable) { false }
    fun lastDismiss(): Long = closedAt

    /** notify = false: the caller closes it on purpose (it already knows), the close callback does not run. */
    fun dismiss(notify: Boolean = true) {
        val w = pw ?: return
        pw = null
        val cb = closeCb
        closeCb = null
        closedAt = SystemClock.uptimeMillis()
        try { w.dismiss() } catch (_: Throwable) { }
        if (notify) { try { cb?.invoke() } catch (_: Throwable) { } }
    }

    private fun dp(ctx: android.content.Context, v: Int): Int = JabraTokens.dp(ctx, v)

    /** Shows [content] under [anchor]. kind decides width and side: options = panel - 68 dp, right; recent = panel - 16 dp, left; menu = 190 dp, right. */
    fun show(anchor: View, p: JabraPrefs, content: View, kind: Int, onClose: () -> Unit): Boolean {
        dismiss(false)
        try {
            val ctx = anchor.context
            val root = anchor.rootView
            if (anchor.windowToken == null) return false
            val rl = IntArray(2); root.getLocationOnScreen(rl)
            val rootW = root.width
            val rootH = root.height
            if (rootW <= 0 || rootH <= 0) return false
            val margin = dp(ctx, 8)
            val w = (when (kind) { K_OPTIONS -> rootW - dp(ctx, 68); K_RECENT -> rootW - 2 * margin; else -> dp(ctx, 190) }).coerceIn(dp(ctx, 160), rootW)
            val x = if (kind == K_RECENT) rl[0] + margin else rl[0] + rootW - w - margin
            val loc = IntArray(2); anchor.getLocationOnScreen(loc)
            val y = loc[1] + anchor.height + dp(ctx, 4)

            val box = FrameLayout(ctx)
            val g = GradientDrawable()
            g.setColor(JabraTokens.cardFill(p, false))
            g.setStroke(dp(ctx, 1).coerceAtLeast(1), JabraTokens.cardStroke(p, true, false))
            g.cornerRadius = dp(ctx, 14).toFloat()
            box.background = g
            val sv = ScrollView(ctx)
            sv.isVerticalScrollBarEnabled = false
            sv.addView(content)
            box.addView(sv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            box.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            val contentH = box.measuredHeight
            val space = (rl[1] + rootH) - y - dp(ctx, 6)
            val cap = Math.min((rootH * 0.7f).toInt(), space).coerceAtLeast(dp(ctx, 120))
            val h = Math.min(contentH, cap)

            val win = PopupWindow(box, w, h, false)
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.isTouchable = true
            win.isFocusable = false
            win.isOutsideTouchable = true
            win.setTouchInterceptor { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) { dismiss(true); true } else false }   // tap outside closes
            win.setOnDismissListener { if (pw === win) { pw = null; val cb = closeCb; closeCb = null; closedAt = SystemClock.uptimeMillis(); try { cb?.invoke() } catch (_: Throwable) { } } }
            try { win.elevation = dp(ctx, 8).toFloat() } catch (_: Throwable) { }
            ToolTip.inScreen(win)
            closeCb = onClose
            pw = win
            win.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
            return true
        } catch (_: Throwable) {
            dismiss(false)
            return false
        }
    }

    // ------------------------------------------------------------------ small pieces

    private fun header(ctx: android.content.Context, p: JabraPrefs, text: String): TextView {
        val t = TextView(ctx)
        t.text = text
        t.textSize = 10f
        t.letterSpacing = 0.08f
        t.setTextColor(ReplaceCompact.dimInk(p))
        t.setPadding(dp(ctx, 6), dp(ctx, 8), dp(ctx, 6), dp(ctx, 2))
        return t
    }

    private fun rowBg(ctx: android.content.Context, p: JabraPrefs): StateListDrawable {
        val sl = StateListDrawable()
        val pr = GradientDrawable(); pr.setColor(JabraTokens.withAlpha(ReplaceCompact.ink(p), 0x22)); pr.cornerRadius = dp(ctx, 8).toFloat()
        sl.addState(intArrayOf(android.R.attr.state_pressed), pr)
        sl.addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        return sl
    }

    /** The tick box (A2): 18 dp, 2 dp border, filled accent + white check when ON. */
    private fun tickBox(ctx: android.content.Context, p: JabraPrefs, on: Boolean): TextView {
        val bx = TextView(ctx)
        val g = GradientDrawable()
        g.cornerRadius = dp(ctx, 5).toFloat()
        g.setColor(if (on) JabraTokens.ACCENT else Color.TRANSPARENT)
        g.setStroke(dp(ctx, 2).coerceAtLeast(2), if (on) JabraTokens.ACCENT else JabraTokens.withAlpha(ReplaceCompact.ink(p), 0x80))
        bx.background = g
        bx.text = if (on) "\u2713" else ""
        bx.textSize = 12f
        bx.setTypeface(bx.typeface, Typeface.BOLD)
        bx.setTextColor(Color.WHITE)
        bx.gravity = Gravity.CENTER
        bx.layoutParams = LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18)).also { lp -> lp.setMargins(0, 0, dp(ctx, 10), 0) }
        return bx
    }

    /** One 40 dp row: optional tick box, label, optional dim value on the right. */
    private fun row(ctx: android.content.Context, p: JabraPrefs, host: JabraHost, label: String, tick: Boolean?, value: String, danger: Boolean, onClick: () -> Unit): View {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(ctx, 6), 0, dp(ctx, 6), 0)
        r.background = rowBg(ctx, p)
        if (tick != null) r.addView(tickBox(ctx, p, tick))
        val t = TextView(ctx)
        t.text = label
        t.textSize = 14f
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        t.setTextColor(if (danger) JabraTokens.WARN else ReplaceCompact.ink(p))
        r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) {
            val v = TextView(ctx)
            v.text = value
            v.textSize = 12f
            v.setTextColor(ReplaceCompact.dimInk(p))
            r.addView(v)
        }
        r.contentDescription = label + (if (tick == true) ", on" else if (tick == false) ", off" else "") + (if (value.isNotEmpty()) " " + value else "")
        r.isClickable = true
        r.setOnClickListener { v -> try { host.feedback(v) } catch (_: Throwable) { }; try { onClick() } catch (_: Throwable) { } }
        r.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 40))
        return r
    }

    private fun holder(ctx: android.content.Context, build: (LinearLayout) -> Unit): Live {
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 8), dp(ctx, 8))
        val redraw: () -> Unit = { try { col.removeAllViews(); build(col) } catch (_: Throwable) { } }
        redraw()
        return Live(col, redraw)
    }

    // ------------------------------------------------------------------ A2: Options popover
    /**
     * [Text | Word | Regex] + MATCH / REPLACEMENT / MORE groups. optNow / protectNow are read on every redraw (the options object is the panel's own).
     * onMode(i) / onToggle(id) apply the OLD change (opt.mode = i / ReplaceOpts.toggle + optChanged()); the popover stays open and redraws itself.
     */
    fun optionsContent(
        ctx: android.content.Context, p: JabraPrefs, host: JabraHost, optNow: () -> ReplaceEngine.Opt, protectNow: () -> Int,
        onMode: (Int) -> Unit, onToggle: (String) -> Unit, onNever: () -> Unit, onHelp: () -> Unit
    ): Live {
        lateinit var live: Live
        live = holder(ctx) { col ->
            val o = optNow()
            col.addView(ReplaceSlim.segmented(ctx, p, host, o.mode) { i -> onMode(i); live.redraw() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 36)))
            for (sec in ReplaceOpts.sections(o, protectNow())) {
                col.addView(header(ctx, p, sec.header))
                for (it in sec.items) {
                    val id = it.id
                    if (it.boxTick) col.addView(row(ctx, p, host, it.label, it.ticked, "", false) { onToggle(id); live.redraw() })
                    else col.addView(row(ctx, p, host, it.label, null, it.value, false) { if (id == ReplaceOpts.NEVER) onNever() else if (id == ReplaceOpts.HELP) onHelp() })
                }
            }
        }
        return live
    }

    // ------------------------------------------------------------------ A3: Recent popover
    fun recentContent(
        ctx: android.content.Context, p: JabraPrefs, host: JabraHost, pairs: () -> List<RecentPairs.Pair>, askClear: () -> Boolean,
        onUse: (RecentPairs.Pair) -> Unit, onRemove: (RecentPairs.Pair) -> Unit, onClear: () -> Unit
    ): Live {
        lateinit var live: Live
        live = holder(ctx) { col ->
            val list = pairs().take(RecentPairs.MAX)
            val head = LinearLayout(ctx)
            head.orientation = LinearLayout.HORIZONTAL
            head.gravity = Gravity.CENTER_VERTICAL
            val h = header(ctx, p, "RECENT PAIRS")
            head.addView(h, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (list.isNotEmpty()) {
                val c = TextView(ctx)
                c.text = if (askClear()) "Sure? Clear" else "Clear all"
                c.textSize = 12f
                c.setTextColor(JabraTokens.WARN)
                c.setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 6), dp(ctx, 2))
                c.isClickable = true
                c.setOnClickListener { v -> try { host.feedback(v) } catch (_: Throwable) { }; onClear(); live.redraw() }
                head.addView(c)
            }
            col.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            if (list.isEmpty()) {
                val e = TextView(ctx)
                e.text = ReplaceCompactPlan.RECENT_EMPTY
                e.textSize = 13f
                e.setTextColor(ReplaceCompact.dimInk(p))
                e.setPadding(dp(ctx, 6), dp(ctx, 8), dp(ctx, 6), dp(ctx, 8))
                col.addView(e)
            } else {
                val labels = ReplaceCompactPlan.recentLabels(list)
                for (i in list.indices) {
                    val pr = list[i]
                    val r = LinearLayout(ctx)
                    r.orientation = LinearLayout.HORIZONTAL
                    r.gravity = Gravity.CENTER_VERTICAL
                    r.setPadding(dp(ctx, 6), 0, 0, 0)
                    r.background = rowBg(ctx, p)
                    val t = TextView(ctx)
                    t.text = labels.getOrElse(i) { "" }
                    t.textSize = 14f
                    t.maxLines = 1
                    t.ellipsize = TextUtils.TruncateAt.END
                    t.setTextColor(ReplaceCompact.ink(p))
                    t.gravity = Gravity.CENTER_VERTICAL
                    t.isClickable = true
                    t.setOnClickListener { v -> try { host.feedback(v) } catch (_: Throwable) { }; onUse(pr) }
                    r.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
                    r.addView(ReplaceCompact.iconButton(ctx, p, host, "c_x", "Remove from Recent", boxed = false) { onRemove(pr); live.redraw() })
                    r.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 40))
                    col.addView(r)
                }
            }
            val n = TextView(ctx)
            n.text = ReplaceCompactPlan.RECENT_NOTE
            n.textSize = 12f
            n.setTextColor(ReplaceCompact.dimInk(p))
            n.setPadding(dp(ctx, 6), dp(ctx, 6), dp(ctx, 6), dp(ctx, 2))
            col.addView(n)
        }
        return live
    }

    // ------------------------------------------------------------------ A6: dots menu (Float / Classic look / Help)
    fun menuContent(ctx: android.content.Context, p: JabraPrefs, host: JabraHost, rows: List<Row>): Live =
        holder(ctx) { col -> for (r in rows) col.addView(row(ctx, p, host, r.label, r.tick, "", r.danger) { r.onClick() }) }
}
