package com.mgb.keyboard

import com.mgb.keyboard.typing.BarSize
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView   // v0.3.3
import com.mgb.keyboard.phonetic.AvroPhonetic
import com.mgb.keyboard.probhat.ProbhatLayout

/** v0.1: minimal English QWERTY keyboard. Every key press is wrapped in try/catch. */
class MgbIme : InputMethodService() {

    private val shiftSt = com.mgb.keyboard.typing.ShiftState()   // v0.0.9: shift / caps lock / auto-capital logic (typing/ShiftState.java)
    private var shift: Boolean                                   // v0.0.9: same name as before, now backed by shiftSt
        get() = shiftSt.isShift()
        set(v) { shiftSt.setShift(v) }
    private var shiftBtn: Button? = null                         // v0.0.9: to show caps-lock state
    private val letterKeys = mutableListOf<Button>()
    private var customLetters: Map<String, CustomRows> = emptyMap()   // v0.17.6 (K5a.2): custom letter rows per layer "en" / "av" / "pb" (empty = classic only)
    private var classicLetterRows: List<View> = emptyList()   // v0.17.5: the 3 classic rows, hidden while the custom rows show
    private val customShiftBtns = mutableListOf<Button>()     // v0.17.6: shift keys of the custom rows (blue tint like the classic one)
    private var customNr: CustomRows? = null                  // v0.17.6: shared number row (layer "nr")
    private var customBots: Map<String, CustomRows> = emptyMap()   // v0.17.19 (L3): bottom rows by layer id "bot" / "bot_av" / "bot_pb" (only the ones a language shows)
    private var botSpaceBtns: Map<String, Button> = emptyMap()     // v0.17.19 (L3): space bar of each custom bottom row (only when space_lang is ON)
    private var botLangBtns: Map<String, Button> = emptyMap()      // v0.17.19 (L3): language key of each custom bottom row
    private var customRefNr: Set<String> = emptySet()         // v0.17.6: layers whose model refs the number row
    private var customBotOf: Map<String, String> = emptyMap()  // v0.17.19 (L3): letter layer (en / av / pb) -> the bottom-row layer it shows (bot / bot_av / bot_pb)
    private var classicNrRow: View? = null                    // v0.17.6: classic number row / bottom row (hidden while the custom ones show)
    private var classicBotRow: View? = null
    private var classicSpaceBtn: Button? = null
    private var classicLangBtn: Button? = null
    private var customSpaceBtn: Button? = null
    private var customLangBtn: Button? = null
    private val numKeys = mutableListOf<Button>()   // v0.8.6: number-row keys that carry a Bangla digit hint

    // v0.0.3: Avro phonetic state
    private var bangla = false                 // saved in prefs key "bangla"
    private var latinOnly = false              // password / email / URL / number fields: always English
    private val buf = StringBuilder()          // roman letters of the word being typed
    private var sgTools = false                   // v0.10.1 (G2): toolbar page opened from the suggestion row (shown instead of the row)
    private val sg by lazy {   // v0.10.1 (G2): suggestion strip glue
        SuggestController(this, prefs,
            { try { if (buf.isNotEmpty()) toBangla(buf.toString()) else "" } catch (_: Throwable) { "" } },
            { try { currentInputConnection?.getTextBeforeCursor(com.mgb.keyboard.typing.SuggestPlan.LOOKBACK, 0)?.toString() ?: "" } catch (_: Throwable) { "" } },
            { bangla && !latinOnly },
            { latinOnly || pwdField },
            { text, del, fromAvro -> sgApply(text, del, fromAvro) },
            { openClipboard() },
            { prefs.bool("edit_bar", true) },
            { sgTools = true; reshowTop() },   // v0.17.53 (M1)
            { try { commitWord(); switcher.voice() } catch (_: Throwable) { } },
            selected = { try { currentInputConnection?.getSelectedText(0)?.toString() ?: "" } catch (_: Throwable) { "" } },   // v0.10.23 (W9)
            replaceSel = { res, start -> try {
                val ic = currentInputConnection
                if (ic != null) { ic.beginBatchEdit(); ic.commitText(res, 1); ic.setSelection(start, start + res.length); ic.endBatchEdit() }
            } catch (_: Throwable) { } },
            copyText = { t -> setClipText(t) })
    }
    private var langBtn: Button? = null
    private var spaceBtn: Button? = null   // v0.8.9: space key (shows the language name when space_lang is ON)
    private var dandaBtn: Button? = null
    private var periodBtn: Button? = null   // v0.17.18 (L1): classic dot key (label follows the danda-dot rule)
    /** v0.17.18 (L1): Bangla dot key = danda, long-press = full stop (pref danda_key, default ON; off while the separate ? / danda key is shown). */
    private fun dandaDot(): Boolean = try { com.mgb.keyboard.layout.LayoutRoute.dandaDot(prefs.bool("danda_key", com.mgb.keyboard.layout.LayoutRoute.DANDA_DEF), prefs.bool("key_qm", false)) } catch (_: Throwable) { false }

    // v0.0.4 Probhat + v0.0.5 extras state (all new; old fields untouched)
    private var probhat = false                // prefs key "bn_layout" = "probhat"
    private var container: FrameLayout? = null // holds the letters view OR a panel (symbols / numpad / settings)
    private var autoNumpad = false             // numpad was opened automatically for a number/phone field
    private var extrasRow: LinearLayout? = null // (old v0.0.4 Probhat vowel row; not built any more since v0.9.10.3)
    private val pbExtraKeys = mutableListOf<Pair<Button, Array<String>>>()   // v0.9.10.3: Probhat keys inside the 3 letter rows (GONE outside Probhat)
    private val homeGaps = mutableListOf<View>()   // v0.10.25: the two free-space views of the home row (a..l); GONE in Probhat; empty when row_gap is OFF
    // v0.0.6: clipboard history + edit bar
    private var pwdField = false               // true in password fields: nothing is recorded there
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private val clipStore by lazy { ClipStore(JabraPrefs(this), ClipFmtStore(this)) }   // v0.17.39 (M6)
    private val clipPanel by lazy { ClipPanel(this, host, clipStore) { fieldText() }.also { cp -> cp.toVault = { l -> vaultPanel.saveFromClips(l) }; cp.toReplace = { it0 -> openReplaceInClip(it0) } } }   // v0.2.5.1: Add button reads the field; v0.4.4: "To Vault" button
    private val vaultStore by lazy { VaultStore(this) }   // v0.4.4 Personal Text Vault (file vault_v1.json, loaded only when the panel opens)
    private val vaultPanel by lazy { VaultPanel(this, host, vaultStore) { fieldText() } }   // v0.4.4
    private val studioPanel by lazy { ThemeStudio(this, host) }   // v0.4.8 custom theme studio
    private val ttPanel by lazy { TextToolsPanel(this, host, ImeFmtIo(this) { pwdField }) }   // v0.4.6 text tools
    private val rpPanel by lazy { ReplacePanel(this, host, ImeFmtIo(this) { pwdField }).also { rp -> rp.clipList = { try { clipStore.view("") } catch (_: Throwable) { emptyList<com.mgb.keyboard.clip.ClipList.Item>() } } } }   // v0.24.0 (R1): advanced Find & Replace; v0.38.0 (P1): clipList = the paste list of the typing view
    private val keyMapPanel by lazy { KeyMapPanel(this, host) }   // v0.16.5 (X5) key map cheat sheet (reads no pref)
    private val profilePanel by lazy { ProfilePanel(this, host, ProfileStore(this)) }   // v0.5.1 workspace profiles (file profiles_v1.json, read only when the panel opens)
    private val prefs by lazy { JabraPrefs(this) }
    private val panels by lazy { JabraPanels(this, host) }
    private val morePanel by lazy { MorePanel(this, host) }   // v0.0.9 "More settings" page
    private val gifPanel by lazy { GifPanel(this, host) }   // v0.18.5 GIF panel (KLIPY)
    private val emojiPanel by lazy { EmojiPanelSwitch(this, host) }   // v0.1.0 emoji panel; v0.8.1: new grid panel when the data file is loaded, else the old EmojiPanel
    private val sizePanel by lazy { SizePanel(this, host) }   // v0.1.4 "Size" page
    private val toolbarPanel by lazy { ToolbarPanel(this, host) }   // v0.2.1 "Edit toolbar" page
    private val toolbarQuick by lazy { ToolbarQuickPanel(this, host) }   // v0.2.7 quick add / remove page
    private val padPanel by lazy { PadPanel(this, host, padIo) }   // v0.2.3 cursor / select pad
    private val pcMorePanel by lazy { PcMorePanel(this, host, pcIo) }   // v0.17.51 (PC3): PC More + Num panels
    private val themePanel by lazy { ThemePanel(this, host) }   // v0.2.4 theme picker
    private val padIo = object : PadIo {   // v0.2.3
        override fun sendKey(code: Int, meta: Int) { this@MgbIme.padSend(code, meta) }
        override fun edit(kind: String) { this@MgbIme.editAction(kind) }
        override fun jump(top: Boolean, selectOn: Boolean) { this@MgbIme.padJump(top, selectOn) }   // v0.17.36 (M3)
        override fun word(left: Boolean, selectOn: Boolean) { this@MgbIme.padWord(left, selectOn) }   // v0.45.3
        override fun delWord() { this@MgbIme.padDelWord() }   // v0.51.0: pad key "Backspace Word"
        override fun delFwd() { this@MgbIme.padDelFwd() }   // v0.51.0: pad key forward Delete
        override fun info(): IntArray? = this@MgbIme.padInfo()   // v0.51.0: live status line (Ln / Col / selection count)
    }
    private val tbHost = object : ToolbarHost {   // v0.2.1
        override fun makeKey(id: String): Button? = this@MgbIme.toolbarKey(id)
    }
    private val typingPanel by lazy { TypingPanel(this, host) }   // v0.1.1 "Typing options" page
    private val spaceHelper by lazy { SpaceHelper(prefs) }   // v0.1.1 double space
    private val switcher by lazy { ImeSwitcher(this) }   // v0.1.1 Globe / Voice key
    private val pcState = com.mgb.keyboard.typing.PcState()   // v0.1.2 PC mode state (mode itself = pref pc_mode)
    private var pcRows: PcRows? = null   // v0.1.2
    private val fmtPanel by lazy { FormatterPanel(this, host, ImeFmtIo(this) { pwdField }) { try { val all = clipStore.view(""); val ord = com.mgb.keyboard.typing.ClipPickPlan.newestFirst(LongArray(all.size) { i -> clipStore.madeOf(all[i].text) }); ord.map { i -> Pair(all[i].text, clipStore.fmtOf(all[i].text)) } } catch (_: Throwable) { emptyList() } } }   // v0.84.2: newest COPIED first (the history view is pinned-first, not time order)   // v0.0.8 novel formatter
    private val host = object : JabraHost {
        override fun typeText(s: String) { this@MgbIme.typeText(s) }
        override fun commitWord() { this@MgbIme.commitWord() }
        override fun backspace() { this@MgbIme.onBackspace() }
        override fun enter() { this@MgbIme.doEnter() }   // v0.0.9: was sendDownUpKeyEvents(ENTER) - now uses the app's Send/Search/Go action when it has one
        override fun pickKeyboard() { this@MgbIme.pickKeyboard() }   // v0.0.9
        override fun runAction(a: String) { this@MgbIme.atAction(a) }   // v0.17.21 (L5b)
        override fun isBanglaPhonetic(): Boolean = try { this@MgbIme.phoneticOn() || (this@MgbIme.probhatOn() && this@MgbIme.ridmikOn()) } catch (_: Throwable) { false }   // v0.17.61 (R1): Probhat in the Ridmik look uses the Bengali number page too   // v0.17.55 (M3)
        override fun showLetters() { this@MgbIme.showLetters() }
        override fun showPanel(name: String) { if (name == "rpnew") this@MgbIme.openReplaceFresh() else this@MgbIme.showPanel(name) }   // v0.28.0 (R3): tile / search route for Find & Replace = reset first (ReplacePanel itself refreshes with showPanel("replace"), which must NOT reset)
        override fun feedback(v: View) { this@MgbIme.feedback(v) }
        override fun keyHeightDp(): Int = this@MgbIme.keyDp()
        override fun layoutChanged() { this@MgbIme.applyLayoutPref() }
        override fun fieldText(): String = this@MgbIme.fieldText()   // v0.5.0
        override fun currentApp(): String = try { currentInputEditorInfo?.packageName ?: "" } catch (_: Throwable) { "" }   // v0.10.18 (W6.1)
        override fun pasteFormatted(text: String, html: String): Boolean = this@MgbIme.pasteFormatted(text, html)   // v0.17.40 (M7)
    }

    override fun onCreateInputView(): View {
        return try {
            letterKeys.clear(); numKeys.clear()
            val c = FrameLayout(this)
            c.addView(buildKeyboard())
            container = c
            try { KeyPopup.attachHost(c) } catch (_: Throwable) { }   // v0.9.9 (V4): overlay bubble view on top of the keyboard
            c
        } catch (e: Throwable) {
            LinearLayout(this) // empty view instead of crashing
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun key(label: String, weight: Float, mk: () -> Button = { Button(this) }, onClick: () -> Unit): Button {   // v0.17.2 (K2): mk = which Button class (default = the same Button as before)
        val b = mk()
        b.text = label
        b.isAllCaps = false
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(0, 0, 0, 0)
        try { JabraThemes.style(prefs, b) } catch (_: Throwable) { }   // v0.1.0: theme colours (Classic = no change)
        try { com.mgb.keyboard.typing.KeyDesc.describe(label)?.let { b.contentDescription = it } } catch (_: Throwable) { }   // v0.10.20 (W7): spoken name for symbol keys (letters / digits: null = unchanged)
        b.setOnClickListener {
            val ps = KeyCfg.pStart()   // v0.9.10 (V5): meter (OFF = 0)
            try { if (KeyCfg.clickBuzz(b)) feedback(b) } catch (_: Throwable) { }   // v0.0.5: haptic/sound (own try, never blocks typing); v0.9.1: skipped when fb_down already buzzed at finger-down
            try { onClick() } catch (_: Throwable) { }
            KeyCfg.pEnd(com.mgb.keyboard.typing.KeyTiming.HANDLER, ps); KeyCfg.pCommit()
        }
        val lp = LinearLayout.LayoutParams(0, dp(keyDp()), weight)   // v0.0.5: 48dp unless user changed height
        val g = try { dp(com.mgb.keyboard.typing.SizePct.gapDp(prefs.int("key_gap", -1))) } catch (_: Throwable) { dp(2) }   // v0.3.0: key gap setting
        val gv = try { dp(com.mgb.keyboard.typing.EdgePlan.vGapDp(prefs.int("row_vgap", -1), com.mgb.keyboard.typing.SizePct.gapDp(prefs.int("key_gap", -1)))) } catch (_: Throwable) { g }   // v0.10.26: up-down gap (unset = same as the key gap = old)
        lp.setMargins(g, gv, g, gv)
        b.layoutParams = lp
        return b
    }

    /** v0.1.5: function key colour (only when look = Jabra; Classic = unchanged). */
    private fun fn(b: Button): Button { try { JabraLook.shape(prefs, b, JabraLook.FUNC) } catch (_: Throwable) { }; return b }

    private fun row(): LinearLayout {
        val r = GapRow(this)   // v0.9.10.4: a tap in the key gap goes to the nearest key (was lost)
        r.orientation = LinearLayout.HORIZONTAL
        return r
    }

    /** v0.1.1: space key = normal space, or double-space period / tab (settings ds_period / ds_tab, default OFF). Not in password / email / URL / number fields. */
    private fun spaceKey() {
        if (ReplaceMainKb.active()) { typeText(" "); return }   // v0.75.0 (P10): typing into Replace > Find / With: a plain space (no auto-correct, no double-space period: they would edit the APP's text)
        if (try { sg.autoCorrectOnSpace() } catch (_: Throwable) { false }) { try { sg.noteSpace() } catch (_: Throwable) { }; return }   // v0.10.3 (G3.2): typo fixed on space (pref ac_on, default OFF); v0.17.34 (M1): its trailing space counts too
        val done = try { !latinOnly && !pwdField && spaceHelper.handle(currentInputConnection, android.os.SystemClock.uptimeMillis(), bangla) } catch (_: Throwable) { false }
        if (!done) { typeText(" "); try { sg.noteSpace() } catch (_: Throwable) { } }   // v0.17.34 (M1): "word " + , . ! ? removes the space
    }

    private var pendingKind = com.mgb.keyboard.typing.AutoCapGate.E_JUMP   // v0.6.1: what WE just typed; consumed by the next onUpdateSelection (default JUMP = ask)

    /** v0.10.1 (G2): a tap on a suggestion: replace the word being typed by [text] (word + space). */
    private fun sgApply(text: String, del: Int, fromAvro: Boolean) {
        if (fromAvro) buf.setLength(0)   // typeText() below replaces the composing text
        else if (del > 0) { currentInputConnection?.deleteSurroundingText(del, 0); try { histBack(del) } catch (_: Throwable) { } }   // v0.20.0 (H1)
        typeText(text)
    }

    private fun typeText(s: String) {
        if (ReplaceMainKb.type(s)) return   // v0.68.0 (MAINKB): the main keyboard is typing into Replace > Find / With
        try { sg.punctFix(s) } catch (_: Throwable) { }   // v0.10.6: "hello ," > "hello," right after a tapped suggestion (pref sp_punct, default ON)
        try { sg.noteTyped(s) } catch (_: Throwable) { }   // v0.10.2 (G3.1): learn the finished word (only when learn_on is ON; a pref read otherwise)
        try { sg.schedule() } catch (_: Throwable) { }   // v0.10.1 (G2): only restarts a 50 ms timer
        try { pendingKind = com.mgb.keyboard.typing.AutoCapGate.kindOf(s) } catch (_: Throwable) { pendingKind = com.mgb.keyboard.typing.AutoCapGate.E_JUMP }   // v0.6.1
        currentInputConnection?.commitText(s, 1)
        try { histType(s) } catch (_: Throwable) { }   // v0.20.0 (H1): typing history (does nothing unless pref hist_on = ON and the field is allowed)
    }

    // v0.20.0 (H1) typing history hooks. Only text the person TYPED is passed on: letters, symbols, emoji, number pad, suggestion taps, Avro / Probhat words.
    // Pasted clips, vault, text tools and formatter reach typeText() while their panel is open (inPanel) and are NOT passed on; direct commitText paste paths never call these.
    private fun histOk(): Boolean = !pwdField && (!inPanel || shownPanel == "emoji" || shownPanel == "numpad" || shownPanel == "symbols")
    private fun histType(s: String) { if (histOk()) HistStore.type(s) }
    private fun histBack(n: Int) { if (histOk()) HistStore.back(n) }
    private fun histFlushBuf() { if (buf.isNotEmpty()) histType(toBangla(buf.toString())) }   // an Avro word still being typed stays in the field when the cursor / field changes

    private fun letter(c: Char): Button {
        val b = key(c.toString(), 1f) { onLetter(c) }
        b.tag = c                       // v0.0.4: remember which letter this key is (labels change in Probhat mode)
        letterKeys.add(b)
        try { val lp = prefs.int("letter_pct", -1); if (com.mgb.keyboard.typing.SizePct.letterValid(lp)) b.textSize = com.mgb.keyboard.typing.SizePct.letterSp(lp) } catch (_: Throwable) { }   // v0.2.8: letter size %
        try { if (prefs.bool("letter_bold", false)) b.setTypeface(b.typeface, android.graphics.Typeface.BOLD) } catch (_: Throwable) { }   // v0.2.9: bold letters
        try { KeyPopup.attach(b, prefs) } catch (_: Throwable) { }   // v0.1.3: popup on keypress (setting key_popup)
        try { HintKeys.attach(b, prefs, hintHost); HintKeys.refresh(b, prefs, hintHost) } catch (_: Throwable) { }   // v0.1.6: long-press hint (replaces the listener, calls KeyPopup.touch)
        return b
    }

    /** v0.17.54 (M2): phonetic Bangla shows + types the Ridmik Avro hints (pref bn_hints, default ON). Bangla fixed keeps no hints. */
    /** v0.17.61 (R1): pref bn_design (0 = Ridmik look = default, 1 = the keyboard's original design). Any problem = Ridmik look. */
    private fun ridmikOn(): Boolean = try { com.mgb.keyboard.typing.BnDesign.ridmik(prefs.int("bn_design", 0)) } catch (_: Throwable) { true }
    private fun pbHintsOn(): Boolean = try { com.mgb.keyboard.typing.ProbhatHints.active(ridmikOn(), bangla, probhat, latinOnly) } catch (_: Throwable) { false }
    private fun pbLabel(c: Char): String = if (ridmikOn()) ProbhatLayout.labelBare(c) else ProbhatLayout.label(c)
    private fun pbExtraLabel(s: String): String = if (ridmikOn()) ProbhatLayout.extraLabelBare(s) else ProbhatLayout.extraLabel(s)
    private fun avroHintsOn(): Boolean = try { com.mgb.keyboard.typing.AvroHints.active(prefs.bool("bn_hints", true), bangla, probhat, latinOnly) } catch (_: Throwable) { false }

    /** v0.1.6: long-press hint letters (English only; v0.17.54: + phonetic Bangla). */
    private val hintHost = object : HintHost {
        override fun hintTypingActive(): Boolean = try { com.mgb.keyboard.typing.LongPressHints.active(true, bangla && !latinOnly && !avroHintsOn() && !pbHintsOn(), pcState.isPc() && pcState.meta() != 0) } catch (_: Throwable) { false }
        override fun hintLabelActive(): Boolean = try { com.mgb.keyboard.typing.LongPressHints.active(true, bangla && !latinOnly && !avroHintsOn() && !pbHintsOn(), false) } catch (_: Throwable) { false }
        override fun banglaNumbers(): Boolean = bangla && !latinOnly   // v0.9.4 (R4)
        override fun avroHints(): Boolean = avroHintsOn()   // v0.17.54 (M2)
        override fun probhatHints(): Boolean = pbHintsOn()   // v0.17.61 (R1)
        override fun holdEdit(kind: String): Boolean = try { if (pcState.isPc() && pcState.meta() != 0) false else { editAction(kind); true } } catch (_: Throwable) { false }   // v0.18.1
        override fun holdEditBlocked(): Boolean = pwdField   // v0.18.1
        override fun typeHint(s: String) { commitWord(); typeText(s) }
        override fun hintFeedback(v: View) { feedback(v) }
    }
    private fun refreshHints() {
        try {
            // v0.6.1: read the 3 prefs ONCE for all 26 keys (was 3 reads per key on every Shift tap)
            val nr = prefs.bool("numrow", true); val cu = prefs.str("hint_custom", ""); val hh = prefs.bool("hint_hide", false)
            letterKeys.forEach { HintKeys.refresh(it, prefs, hintHost, nr, cu, hh) }
            numKeys.forEach { HintKeys.refresh(it, prefs, hintHost, nr, cu, hh) }   // v0.8.6
        } catch (_: Throwable) { try { letterKeys.forEach { HintKeys.refresh(it, prefs, hintHost) } } catch (_: Throwable) { } }
    }

    private fun refreshLetters() {
        try { relabelLetters(); return } catch (_: Throwable) { }   // v0.0.4: handles Latin AND Probhat labels
        letterKeys.forEach { b ->
            val t = b.text.toString()
            b.text = if (shift) t.uppercase() else t.lowercase()
        }
    }

    // ---------- v0.0.3: Avro phonetic hooks (every one is try/catch; on any problem we just type Latin) ----------

    override fun onCreate() {
        super.onCreate()
        try {   // v0.17.69 (S2): Ridmik-like defaults, once, only for settings the user never stored (EN key off, emoji key on, Ridmik bottom row)
            val sp0 = getSharedPreferences("jabra", MODE_PRIVATE)
            val todo = com.mgb.keyboard.typing.RidmikDefaults.toWrite(sp0.getInt(com.mgb.keyboard.typing.RidmikDefaults.PREF_VERSION, 0), sp0.all.keys)
            val ed = sp0.edit()
            for (d in todo) { val v = d[1]; if (v is Boolean) ed.putBoolean(d[0] as String, v) else if (v is Int) ed.putInt(d[0] as String, v) }
            ed.putInt(com.mgb.keyboard.typing.RidmikDefaults.PREF_VERSION, com.mgb.keyboard.typing.RidmikDefaults.VERSION).apply()
        } catch (_: Throwable) { }
        try { bangla = getSharedPreferences("jabra", MODE_PRIVATE).getBoolean("bangla", false) } catch (_: Throwable) { }
        try { probhat = prefs.str("bn_layout", "avro") == "probhat" } catch (_: Throwable) { probhat = false }
        try { EmojiStore.preload(this) } catch (_: Throwable) { }   // v0.8.1: load the emoji file once, in the background
        try { PcSelfTest.run = { pcSelfTest() } } catch (_: Throwable) { }   // v0.17.52 (PC4)
        // v0.0.6: listen to copy events (only text, only while this keyboard service lives)
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val l = ClipboardManager.OnPrimaryClipChangedListener { captureClip() }
            cm.addPrimaryClipChangedListener(l)
            clipListener = l
        } catch (_: Throwable) { }
    }

    /** v0.17.52 (PC4): key test page self-test. Runs ONLY when the open field belongs to this app (the page's own box). */
    private fun pcSelfTest() {
        try {
            if (currentInputEditorInfo?.packageName != packageName) { com.mgb.keyboard.typing.PcLog.add("self-test: tap the test box of the PC key test page first (it only runs there)"); return }
            PcSelfTest.execute(currentInputConnection, prefs.bool("pc_real_mods", true))
        } catch (_: Throwable) { }
    }

    override fun onDestroy() {
        try { PcSelfTest.run = null } catch (_: Throwable) { }   // v0.17.52 (PC4)
        try {
            val l = clipListener
            if (l != null) (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(l)
        } catch (_: Throwable) { }
        try { fbTone?.release(); fbTone = null } catch (_: Throwable) { }
        try { keyCfg.release() } catch (_: Throwable) { }   // v0.6.0
        super.onDestroy()
    }

    /** v0.0.6: save the current clipboard text into the history (not in password fields, not if marked sensitive, not if turned OFF). */
    private fun captureClip() {
        try {
            val pwdOn = prefs.bool("clip_pwd", true)   // v0.18.12: "Save copied passwords" (default ON): copies from a password manager / password field are kept like any clip
            if ((pwdField && !pwdOn) || !prefs.bool("clip_on", true)) return
            if (System.currentTimeMillis() - selfClipAt < 1500L) return   // v0.17.40 (M7): the clip we put there ourselves for a formatted paste
            val d = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip ?: return
            if (d.itemCount == 0) return
            val sensitive = try { d.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) ?: false } catch (_: Throwable) { false }
            if (sensitive && !pwdOn) return   // v0.18.12: Android marks password-manager copies as sensitive; with clip_pwd ON they are saved too
            var t: String? = null   // v0.16.15 (E3): first item that has text (was: item 0 only)
            var html: String? = null   // v0.17.39 (M6): the html of that same item (null = plain)
            for (i in 0 until d.itemCount) { val s = try { d.getItemAt(i).coerceToText(this)?.toString() } catch (_: Throwable) { null }; if (!s.isNullOrBlank()) { t = s; html = try { d.getItemAt(i).htmlText } catch (_: Throwable) { null }; break } }
            try { if (ClipImages.on(prefs) && ClipImages.capture(this, d) && (t == null || com.mgb.keyboard.typing.ClipImgPlan.isImageUriText(t))) return } catch (_: Throwable) { }   // v0.18.1: a copied image / screenshot is kept as a picture; its content:// address is not a text clip
            if (t == null) return
            clipStore.addCaptured(t, html)   // v0.16.15 (E3): texts longer than 2000 characters were dropped before (now up to 20000)
        } catch (_: Throwable) { }
    }

    /** v0.18.1: paste a stored clipboard image. Stage 1: the editor takes the picture directly (commitContent); stage 2: put it on the system clipboard and paste; stage 3: false (the panel shows a short note). */
    private fun pasteImage(f: java.io.File, mime: String): Boolean {
        try {
            if (pwdField) return false
            commitWord()
            val ic = currentInputConnection ?: return false
            val ei = currentInputEditorInfo ?: return false
            val uri = androidx.core.content.FileProvider.getUriForFile(this, packageName + ".fileprovider", f)
            try {
                val types = androidx.core.view.inputmethod.EditorInfoCompat.getContentMimeTypes(ei)
                if (types.any { android.content.ClipDescription.compareMimeTypes(mime, it) }) {
                    val info = androidx.core.view.inputmethod.InputContentInfoCompat(uri, android.content.ClipDescription("Jabra", arrayOf(mime)), null)
                    val fl = if (android.os.Build.VERSION.SDK_INT >= 25) androidx.core.view.inputmethod.InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION else 0
                    if (androidx.core.view.inputmethod.InputConnectionCompat.commitContent(ic, ei, info, fl, null)) return true
                }
            } catch (_: Throwable) { }
            try {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                selfClipAt = System.currentTimeMillis()
                cm.setPrimaryClip(ClipData.newUri(contentResolver, "Jabra", uri))
                selfClipAt = System.currentTimeMillis()
                if (ic.performContextMenuAction(android.R.id.paste)) return true
            } catch (_: Throwable) { }
        } catch (_: Throwable) { }
        return false
    }
    init { try { ClipImages.pasteHook = { f, m -> pasteImage(f, m) } } catch (_: Throwable) { } }   // v0.18.1

    private fun clipText(): String? = try {
        val d = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        if (d == null || d.itemCount == 0) null else d.getItemAt(0).coerceToText(this)?.toString()
    } catch (_: Throwable) { null }

    private fun setClipText(s: String) {
        try { (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("jabra", s)) } catch (_: Throwable) { }
    }

    /** v0.0.6 edit bar: stage 1 = the editor's own action; stage 2 = we do it ourselves; paste-plain is always text only. */
    private fun editAction(kind: String) {
        commitWord()
        if (ReplaceMainKb.active()) { ReplaceMainKb.edit(kind); return }   // v0.68.0 (MAINKB): Paste goes to Find / With, the app's text is never touched
        val ic = currentInputConnection ?: return
        when (kind) {
            "all" -> if (!ic.performContextMenuAction(android.R.id.selectAll)) {
                InputSafe.key(ic, KeyEvent.KEYCODE_A, KeyEvent.META_CTRL_ON)   // v0.3.1: real time + soft-keyboard flags (was time 0)
            }
            "copy" -> if (!ic.performContextMenuAction(android.R.id.copy)) {
                val s = ic.getSelectedText(0)
                if (!s.isNullOrEmpty()) setClipText(s.toString())
            }
            "cut" -> if (!ic.performContextMenuAction(android.R.id.cut)) {
                val s = ic.getSelectedText(0)
                if (!s.isNullOrEmpty()) { setClipText(s.toString()); ic.commitText("", 1) }
            }
            "paste" -> if (!ic.performContextMenuAction(android.R.id.paste)) pastePlain()
            "plain" -> pastePlain()
            else -> { try { if (!pwdField && EditActions.isEditId(kind)) EditActions.run(ic, kind) } catch (_: Throwable) { } }   // v0.16.13 (X13): select / delete / line items, never in password fields
        }
    }

    // v0.17.40 (M7): paste a clip WITH its format. Stage 1: put text + html on the system clipboard and let the app paste it (same as a normal paste);
    // stage 2: type the html as styled text; stage 3 (false): the caller pastes plain. captureClip ignores the change we cause (selfClipAt).
    @Volatile private var selfClipAt = 0L
    private fun pasteFormatted(text: String, html: String): Boolean {
        try {
            if (pwdField) return false
            commitWord()
            val ic = currentInputConnection ?: return false
            try {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                selfClipAt = System.currentTimeMillis()
                cm.setPrimaryClip(android.content.ClipData.newHtmlText("Jabra", text, html))
                selfClipAt = System.currentTimeMillis()
                if (ic.performContextMenuAction(android.R.id.paste)) {
                    try { pendingKind = com.mgb.keyboard.typing.AutoCapGate.kindOf(text) } catch (_: Throwable) { }
                    return true
                }
            } catch (_: Throwable) { }
            try {
                val sp = android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_LEGACY)
                if (sp.isNotEmpty()) { ic.commitText(sp, 1); try { pendingKind = com.mgb.keyboard.typing.AutoCapGate.kindOf(text) } catch (_: Throwable) { }; return true }
            } catch (_: Throwable) { }
        } catch (_: Throwable) { }
        return false
    }

    private fun pastePlain() {
        val t = clipText() ?: return
        currentInputConnection?.commitText(t, 1)
    }

    /** v0.2.5.1: text for the clipboard "Add" button = selected text, else the whole field text. "" on any problem or in password fields. */
    private fun fieldText(): String = try {
        if (pwdField) "" else {
            commitWord()
            val ic = currentInputConnection
            if (ic == null) "" else {
                val sel = ic.getSelectedText(0)?.toString()
                if (!sel.isNullOrEmpty()) sel
                else (ic.getTextBeforeCursor(2001, 0)?.toString() ?: "") + (ic.getTextAfterCursor(2001, 0)?.toString() ?: "")
            }
        }
    } catch (_: Throwable) { "" }

    private fun openClipboard() {
        captureClip()   // v0.16.15 (E3): catch a copy the listener missed
        clipPanel.reset()
        showPanel("clipboard")
    }

    /** v0.0.8: opens the novel formatter panel (never in password fields). */
    private fun openFormatter() {
        if (pwdField) return
        fmtPanel.reset()
        showPanel("format")
    }

    /** v0.4.4: opens the Personal Text Vault panel (file is read now, not before). */
    private fun openVault() {
        vaultPanel.reset()
        showPanel("vault")
    }

    // v0.17.70 (S4): Ridmik shows a search icon on Enter when the field wants Search. Same key, same action (doEnter), only the drawn icon changes.
    private val enterBtns = mutableListOf<Button>()
    private fun enterIconName(imeOptions: Int): String = try {
        if (prefs.bool("enter_action", true) && com.mgb.keyboard.typing.EnterAction.decide(imeOptions) == 3) "search" else "enter"   // 3 = IME_ACTION_SEARCH
    } catch (_: Throwable) { "enter" }
    private fun enterIcon(b: Button): Button {
        try {
            JabraIcons.putThemed(this, b, enterIconName(currentInputEditorInfo?.imeOptions ?: 0))
            enterBtns.removeAll { it.parent == null }
            enterBtns.add(b)
        } catch (_: Throwable) { }
        return b
    }
    private fun refreshEnterIcons(info: EditorInfo?) {
        try {
            val n = enterIconName(info?.imeOptions ?: 0)
            enterBtns.removeAll { it.parent == null }
            enterBtns.forEach { JabraIcons.putThemed(this, it, n) }
        } catch (_: Throwable) { }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        try { histFlushBuf() } catch (_: Throwable) { }   // v0.20.0 (H1): the word still being typed in the OLD field (decided by the old field's rules)
        refreshEnterIcons(info)   // v0.17.70 (S4)
        try { fixLangState() } catch (_: Throwable) { }   // v0.17.62 (R2): English / a layout switched off in settings while it was active
        try { val pk = info?.packageName; if (pk != pcLastPkg) { if (pcLastPkg != null) pcResetMods(); pcLastPkg = pk } } catch (_: Throwable) { }   // v0.17.49 (PC1): app (package) change = no stuck Ctrl
        try { if (prefs.bool("bk_auto", true) && prefs.int("bk_day", 0) != BackupStore.today()) BackupStore.autoIfDue(this) } catch (_: Throwable) { }   // v0.4.0: auto backup once per day (background Thread)
        try { if (!prefs.bool("pc_remember", true) && prefs.bool("pc_mode", false)) { prefs.setBool("pc_mode", false); pcState.setPc(false); showLetters() } } catch (_: Throwable) { }   // v0.1.2: Remember mode OFF = always start in Phone mode
        try {
            buf.setLength(0)
            val t = info?.inputType ?: 0
            val cls = t and InputType.TYPE_MASK_CLASS
            val v = t and InputType.TYPE_MASK_VARIATION
            latinOnly = cls != InputType.TYPE_CLASS_TEXT ||
                v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                v == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                (v == InputType.TYPE_TEXT_VARIATION_URI && !(try { prefs.bool("bn_url", true) } catch (_: Throwable) { false }))   // v0.19.7: browser address / search bars report "URL" = Bangla was forced to English; pref bn_url (default ON) lets Bangla work there, OFF = old rule
            pwdField = v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)   // v0.0.6
            // v0.48.0: a NEW field (restarting = false), e.g. keyboard hidden with Back and opened again in another field, always starts
            // with the normal letters: reset the auto-open state + the pad's Select, and close a pad that was left open. A restart
            // (restarting = true) is untouched, so a pad the user opened keeps staying open (PanelKeep rule).
            if (!restarting) {
                cancelAutoPad()
                try { padPanel.reset() } catch (_: Throwable) { }
                if (inPanel && shownPanel == "pad") showLetters()   // showLetters() also clears autoPadOpen
                autoPadOpen = false
            }
            val keepP = try { com.mgb.keyboard.typing.PanelKeep.keepPanel(restarting, inPanel, autoNumpad) } catch (_: Throwable) { false }   // v0.17.35 (M2): input restart must not close a panel the user opened (cursor pad, clipboard ...)
            if (sgTools) { sgTools = false; if (!(try { com.mgb.keyboard.typing.PanelKeep.keepForRowReset(inPanel, autoNumpad) } catch (_: Throwable) { false })) showLetters() }   // v0.10.1 (G2): a new field starts with the suggestion row again; v0.17.35 (M2): not on a restart with a panel open
            captureClip()   // v0.0.6: catch text copied while we were not listening
            // v0.0.5: number / phone field -> number pad automatically (setting "numpad_auto"); other field -> back to letters
            try {
                val isNum = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
                if (keepP) { }   // v0.17.35 (M2): restart with a user-opened panel: leave it alone
                else if (isNum && prefs.bool("numpad_auto", true)) { autoNumpad = true; showPanel("numpad") }
                else if (autoNumpad) { autoNumpad = false; showLetters() }
            } catch (_: Throwable) { }
            try { shiftSt.reset(); autoCapUpdate() } catch (_: Throwable) { }   // v0.0.9: new field = shift/caps off, then sentence-start rule
            try { refreshLetters() } catch (_: Throwable) { }   // v0.0.4: Probhat labels follow the field type
        } catch (_: Throwable) { latinOnly = false }
        try { HistStore.onField(this, prefs, info, restarting) } catch (_: Throwable) { }   // v0.20.0 (H1): may this field be recorded? (also removes expired entries)
        try { autoProfile(info?.packageName) } catch (_: Throwable) { }   // v0.10.19 (W6.2): auto-profile per app (pref ap_on, default OFF)
        try { checkRule() } catch (_: Throwable) { }   // v0.17.17 (K13): layout rule per app / field type
    }

    private var apLast = ""   // v0.10.19 (W6.2): profile applied for the current mapped app (memory only)
    private var builtRule = ""   // v0.17.17 (K13): saved-layout name the keyboard was built with ("" = the active layout)

    /** v0.17.17 (K13): saved layout the layout rules pick now (app > language > screen), "" = the active one. Cheap when there are no rules. */
    private fun ruleName(): String = try {
        LayoutStore.resolveName(this, prefs, currentInputEditorInfo?.packageName ?: "", com.mgb.keyboard.layout.LayoutRoute.layerFor(bangla, latinOnly, probhat), JabraPrefs.isLand(this))
    } catch (_: Throwable) { "" }

    /** v0.17.17 (K13): the rules now pick another layout than the one on screen = build the letters again once (not while a panel is open: it rebuilds when closed). */
    private fun checkRule() {
        try {
            if (container == null || inPanel) return
            if (com.mgb.keyboard.layout.LayoutRules.changed(builtRule, ruleName())) showLetters()
        } catch (_: Throwable) { }
    }

    /** v0.10.19 (W6.2): when ap_on and this app has a mapped profile that is not applied yet and would change something: apply it (same ProfileStore.apply as the panel) and rebuild the letters once. */
    private fun autoProfile(pkg: String?) {
        if (!prefs.bool("ap_on", false) || pkg.isNullOrEmpty()) return
        val map = com.mgb.keyboard.typing.AppProfileMap.parse(prefs.str("ap_json", ""))
        if (map.lookup(pkg).isEmpty()) { apLast = ""; return }   // app without a profile: forget, so coming back applies again
        val name = com.mgb.keyboard.typing.AppProfileApply.pick(map, pkg, apLast) ?: return
        val store = ProfileStore(this)
        val p = com.mgb.keyboard.typing.AppProfileApply.find(name, store.get(), com.mgb.keyboard.typing.ProfileCodec.starters()) ?: return   // deleted profile = ignored
        apLast = name
        if (!com.mgb.keyboard.typing.AppProfileApply.differs(p.values, getSharedPreferences("jabra", MODE_PRIVATE).all)) return   // nothing would change: no rebuild
        if (store.apply(p) && !autoNumpad && !inPanel) showLetters()   // number pad open (number field): the new look shows when the letters come back
    }

    /** v0.3.1: no full-screen "extract" editor in landscape (it hides the app and breaks many apps). Hidden pref fs_extract = true gives the old system behaviour. */
    override fun onEvaluateFullscreenMode(): Boolean =
        try { if (prefs.bool("fs_extract", false)) super.onEvaluateFullscreenMode() else false } catch (_: Throwable) { super.onEvaluateFullscreenMode() }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        cancelAutoPad()   // v0.48.0: keyboard hides = no pending auto-open of the pad
        try { ReplaceMainKb.abort() } catch (_: Throwable) { }   // v0.68.0 (MAINKB)
        try { ReplaceFloatWin.dismissLive() } catch (_: Throwable) { }   // v0.39.3 (FLOAT F4)
        try { FormatFloatWin.dismissLive() } catch (_: Throwable) { }   // v0.45.7: the floating Formatter window never stays on the letters
        try { UiKit.closeSelect() } catch (_: Throwable) { }   // v0.19.6 (S7): an open dropdown list never stays on screen after the keyboard closes
        try { HistStore.flush() } catch (_: Throwable) { }   // v0.20.0 (H1): save typing history when the keyboard hides
        pcResetMods()   // v0.17.49 (PC1): Ctrl must not stay on after the keyboard closes
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        try { ReplaceMainKb.abort() } catch (_: Throwable) { }   // v0.68.0 (MAINKB)
        try { ReplaceFloatWin.dismissLive() } catch (_: Throwable) { }   // v0.39.3 (FLOAT F4)
        try { FormatFloatWin.dismissLive() } catch (_: Throwable) { }   // v0.45.7: the floating Formatter window never stays on the letters
        try { UiKit.closeSelect() } catch (_: Throwable) { }   // v0.19.6 (S7)
        pcResetMods()   // v0.17.49 (PC1)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        pcResetMods()   // v0.17.49 (PC1)
        try { sg.flushLearned() } catch (_: Throwable) { }   // v0.10.2 (G3.1)
        try { histFlushBuf(); HistStore.finish() } catch (_: Throwable) { }   // v0.20.0 (H1): last word, end the run, save (before pwdField is reset)
        buf.setLength(0)
        pwdField = false   // v0.16.15 (E3): was stuck on after a password field = text copied in other apps was never saved
    }

    /** v0.75.0 (P7): the cursor line of the app's text (screen pixels) for the floating Replace window (only used while that window is on the screen). */
    override fun onUpdateCursorAnchorInfo(info: android.view.inputmethod.CursorAnchorInfo?) {
        try { super.onUpdateCursorAnchorInfo(info) } catch (_: Throwable) { }
        try {
            if (info == null || !ReplaceFloatWin.wantsCursor()) return
            val t = info.insertionMarkerTop; val b = info.insertionMarkerBottom; val x = info.insertionMarkerHorizontal
            if (t.isNaN() || b.isNaN() || x.isNaN()) return
            val pts = floatArrayOf(x, t, x, b)
            info.matrix.mapPoints(pts)
            ReplaceFloatWin.cursorInfo(Math.min(pts[1], pts[3]).toInt(), Math.max(pts[1], pts[3]).toInt())
        } catch (_: Throwable) { }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        try {
            // user moved the cursor / tapped elsewhere: forget the word being typed
            if (buf.isNotEmpty() && (candidatesStart < 0 || newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
                try { histFlushBuf() } catch (_: Throwable) { }   // v0.20.0 (H1): the word stays in the field (finishComposingText below)
                buf.setLength(0)
                currentInputConnection?.finishComposingText()
            }
        } catch (_: Throwable) { }
        selNowS = newSelStart; selNowE = newSelEnd   // v0.48.0: the auto-pad timer re-checks this when it fires
        try { if (inPanel && shownPanel == "pad") padPanel.refresh() } catch (_: Throwable) { }   // v0.51.0: the pad's status line follows the cursor
        try { sg.selection(newSelStart, newSelEnd) } catch (_: Throwable) { }   // v0.10.23 (W9): remember the selection (plain assignment)
        try { sg.schedule() } catch (_: Throwable) { }   // v0.10.1 (G2): cursor moved / deleted
        val kind = pendingKind; pendingKind = com.mgb.keyboard.typing.AutoCapGate.E_JUMP   // v0.6.1: consume once; anything we did not type = JUMP
        autoCapUpdate(kind)   // v0.0.9 (has its own try/catch)
        try {
            if (newSelStart != newSelEnd) scheduleAutoPad()   // v0.47.0: setting "auto_pad_select"; v0.48.0: only after the selection has stayed ~180 ms (debounce)
            else {
                cancelAutoPad()   // v0.48.0: let go / deselected before the delay = the pad never opens
                if (autoPadOpen && inPanel && shownPanel == "pad") showLetters(true)   // v0.47.1: the selection that opened the pad is gone (deselected) -> switch back; never fires for a pad the user opened themselves (autoPadOpen stays false for that); v0.48.0: with the soft fade
            }
        } catch (_: Throwable) { }
    }

    // v0.48.0 (debounce): a selection that appears for a moment only (e.g. a finger slipping while reading) must not open the pad.
    // Every non-empty selection update (re)starts a short timer; the pad opens only if the selection is STILL there when it fires.
    private var selNowS = 0
    private var selNowE = 0
    private val autoPadRun = Runnable { try { autoPadFire() } catch (_: Throwable) { } }

    private fun scheduleAutoPad() {
        if (inPanel || pwdField) return   // same early outs as autoOpenPadForSelection(): nothing to wait for
        try { pcIdleHandler.removeCallbacks(autoPadRun) } catch (_: Throwable) { }
        val ms = com.mgb.keyboard.typing.PadGesture.delayMs(try { prefs.int("pad_delay", com.mgb.keyboard.typing.PadGesture.DELAY_DEF) } catch (_: Throwable) { com.mgb.keyboard.typing.PadGesture.DELAY_DEF })   // v0.48.1: setting "pad_delay" (Instant / Short / Normal / Long)
        if (ms <= 0L) { autoOpenPadForSelection(); return }   // Instant = open at once (v0.47 behaviour)
        try { pcIdleHandler.postDelayed(autoPadRun, ms) } catch (_: Throwable) { }
    }

    private fun cancelAutoPad() {
        try { pcIdleHandler.removeCallbacks(autoPadRun) } catch (_: Throwable) { }
    }

    private fun autoPadFire() {
        if (selNowS != selNowE) autoOpenPadForSelection()   // still a non-empty selection (last one the app reported)? (not getSelectedText(): some apps return null for it)
    }

    /**
     * v0.47.0: setting "auto_pad_select" (default ON, app Settings -> Cursor pad: auto-open on text selection).
     * The app/field just got a non-empty selection (e.g. the user long-pressed a word with the system's own
     * selection handles) -> open the cursor pad with Select already ON, so arrow / Home / End / word keys
     * continue extending that same selection right away. Only fires from the normal letters keyboard: never while
     * another panel is already open (including the pad itself -- so our own Select-ON arrow presses, which also
     * produce a non-empty selection, do not re-trigger this), and never in a password field.
     * v0.47.1: also sets autoPadOpen so a later deselect (see onUpdateSelection above) can close this particular
     * pad session again -- a manually-opened pad never sets this flag, so it is never auto-closed.
     */
    private fun autoOpenPadForSelection() {
        if (inPanel) return
        if (pwdField) return
        if (!prefs.bool("auto_pad_select", true)) return
        try {
            padPanel.forceSelectOn()
            shownPanel = "pad"; inPanel = true   // showPanel("pad") below reads these to decide keepSelect; see PadPanel.forceSelectOn() doc
            showPanel("pad", true)   // v0.48.0: forceFade = the same soft fade a tapped panel gets (the pre-set inPanel / shownPanel above made showPanel think the pad was already open)
            autoPadOpen = inPanel && shownPanel == "pad"   // v0.47.1: only true if the pad is actually the thing on screen now (showPanel can still fall back to letters on failure)
        } catch (_: Throwable) { }
    }

    // ---------- v0.0.9: typing basics ----------

    /** Enter key: if the app asked for an action (Send / Search / Go / Next / Done) do that, else a normal Enter. Setting "enter_action". */
    private fun doEnter() {
        if (ReplaceMainKb.active()) { commitWord(); ReplaceMainKb.enter(); return }   // v0.68.0 (MAINKB): Enter = next field / done
        try { HistStore.enter() } catch (_: Throwable) { }   // v0.20.0 (H1): Enter ends the entry
        try {
            if (prefs.bool("enter_action", true)) {
                val a = com.mgb.keyboard.typing.EnterAction.decide(currentInputEditorInfo?.imeOptions ?: 0)
                if (a >= 0 && currentInputConnection?.performEditorAction(a) == true) return
            }
        } catch (_: Throwable) { }
        InputSafe.enter(currentInputConnection)   // v0.3.1: same key event; new-line text if the app refuses it
    }

    /** Opens the phone's own keyboard picker (switch to another keyboard). */
    private fun pickKeyboard() {
        try { (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showInputMethodPicker() } catch (_: Throwable) { }
    }

    /** Sentence-start capital for English typing (setting "autocap"). The field decides (inputType flags). Not used for Avro/Probhat (Avro uses capitals on purpose). */
    private fun autoCapUpdate(kind: Int = com.mgb.keyboard.typing.AutoCapGate.E_START) {
        try {
            if (!prefs.bool("autocap", true)) return
            if (phoneticOn() || probhatOn()) return
            val ic = currentInputConnection ?: return
            val inType = currentInputEditorInfo?.inputType ?: 0
            // v0.6.1: a plain letter we just typed cannot start a sentence -> skip the cross-process call (all other events still ask)
            try { if (!com.mgb.keyboard.typing.AutoCapGate.shouldCheck(kind, (inType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0)) return } catch (_: Throwable) { }
            val want = ic.getCursorCapsMode(inType) != 0
            if (shiftSt.autoCap(want)) refreshLetters()
        } catch (_: Throwable) { }
    }

    /** Caps lock = blue shift key, one-shot shift = light blue, off = normal. */
    private fun shiftVisual() {
        val tint: Int? = if (shiftSt.isCaps()) Color.parseColor("#2271B1") else if (shiftSt.isShift()) Color.parseColor("#9CC3E6") else null
        val tl = if (tint == null) (try { JabraThemes.keyTint(prefs) } catch (_: Throwable) { null }) else android.content.res.ColorStateList.valueOf(tint)   // v0.1.0: off = theme key colour (Classic = null as before)
        try { customShiftBtns.forEach { it.backgroundTintList = tl } } catch (_: Throwable) { }   // v0.17.5 (K5a.1), v0.17.6: every custom shift key
        val b = shiftBtn ?: return
        b.backgroundTintList = tl
    }

    private fun phoneticOn(): Boolean = bangla && !latinOnly && !probhat   // v0.0.4: Probhat is not phonetic
    private fun probhatOn(): Boolean = bangla && !latinOnly && probhat

    // ---------- v0.0.4: Probhat (fixed layout) ----------

    /** Types the Bangla letter for this key. Returns false (-> normal typing) if the key is not in the table or anything fails. */
    private fun probhatType(ch: Char): Boolean {
        val s: String = (try { ProbhatLayout.map(ch) } catch (_: Throwable) { null }) ?: return false
        typeText(s)
        return true
    }

    /** Puts Bangla (Probhat) or Latin labels on the letter keys, and shows/hides the Probhat extra row. */
    /** v0.9.4 (R4): the Latin digit the number-row key [d] types / shows now (Bangla digit when numrow_bn is ON and a Bangla layout is active). */
    private fun numDigit(d: Char): String = try { com.mgb.keyboard.typing.HintStyle.digitLabel(d, prefs.bool("numrow_bn", false), bangla && !latinOnly) } catch (_: Throwable) { d.toString() }

    /** v0.9.4 (R4): number-row labels follow the language / field type (numKeys is empty unless a digit hint or numrow_bn is ON). */
    private fun relabelNumbers() {
        try {
            numKeys.forEach { b ->
                val c = (b.tag as? Char) ?: return@forEach
                val nt = numDigit(c)
                if (!nt.contentEquals(b.text)) b.text = nt
            }
        } catch (_: Throwable) { }
    }

    /**
     * v0.17.6 (K5a.2): shows the custom rows of the layer of the current language (en / av / pb; password / email / URL fields = en) and hides the classic rows;
     * a layer without custom rows keeps the classic keyboard. The shared number row / bottom row follow the layer's references. Labels follow shift. No-op when custom is off.
     */
    private fun refreshCustomRows() {
        if (customLetters.isEmpty()) return
        val layer = com.mgb.keyboard.layout.LayoutRoute.layerFor(bangla, latinOnly, probhat)
        val active = customLetters[layer]
        val useC = active != null
        for ((id, cr) in customLetters) {
            val v = if (useC && id == layer) View.VISIBLE else View.GONE
            cr.rows.forEach { if (it.visibility != v) it.visibility = v }
        }
        val cv = if (useC) View.GONE else View.VISIBLE
        classicLetterRows.forEach { if (it.visibility != cv) it.visibility = cv }
        classicNrRow?.let { if (it.visibility != cv) it.visibility = cv }
        val nrV = if (useC && customRefNr.contains(layer)) View.VISIBLE else View.GONE
        customNr?.rows?.forEach { if (it.visibility != nrV) it.visibility = nrV }
        val botId: String = if (useC) (customBotOf[layer] ?: "") else ""   // v0.17.19 (L3): each language shows its own bottom row (or the shared one)
        val botShow = botId.isNotEmpty() && customBots[botId] != null
        for ((bid, bc) in customBots) {
            val bv = if (botShow && bid == botId) View.VISIBLE else View.GONE
            bc.rows.forEach { if (it.visibility != bv) it.visibility = bv }
        }
        val clB = if (botShow) View.GONE else View.VISIBLE   // the classic bottom row is the safety net: it shows whenever the custom one does not
        classicBotRow?.let { if (it.visibility != clB) it.visibility = clB }
        spaceBtn = if (botShow) botSpaceBtns[botId] else classicSpaceBtn
        langBtn = if (botShow) botLangBtns[botId] else classicLangBtn
        try {
            val lb = langBtn
            if (lb != null) { val t = langLabel(); if (!t.contentEquals(lb.text)) lb.text = t }
            val sbn = spaceBtn
            if (sbn != null && prefs.bool("space_lang", false)) { val t = com.mgb.keyboard.typing.LangSwipe.spaceLabel(bangla, probhat); if (!t.contentEquals(sbn.text)) sbn.text = t }
        } catch (_: Throwable) { }
        if (useC) {
            active?.relabel(shift)
            if (nrV == View.VISIBLE) customNr?.relabel(shift)
            if (botShow) customBots[botId]?.relabel(shift)
        }
    }

    /** v0.17.6: number-row text: a Latin digit follows numrow_bn (Bangla digits), anything else is kept. */
    private fun numCustom(o: String): String = if (com.mgb.keyboard.layout.LayoutRoute.isDigit(o)) numDigit(o[0]) else o

    /** v0.17.6 (K5a.2): the space bar of the custom bottom row = the same wiring as the classic one (label slide, language swipe, cursor drag, double space). */
    private fun customSpaceKey(k: com.mgb.keyboard.layout.KeyDef): Button {
        val spaceAction = { commitWord(); spaceKey() }
        val slideOn = try { com.mgb.keyboard.typing.SpacePlan.animOn(prefs.bool("space_lang", false), prefs.bool("sp_anim", true), AppMotion.scale(this)) } catch (_: Throwable) { false }
        val sb = key(if (k.label[0].isNotEmpty()) k.label[0] else "space", k.weight, mk = { if (slideOn) SlideButton(this) else Button(this) }) { spaceAction() }
        try { JabraLook.shape(prefs, sb, JabraLook.PILL) } catch (_: Throwable) { }
        val spaceLangOn = try { prefs.bool("space_lang", false) } catch (_: Throwable) { false }
        customSpaceBtn = if (spaceLangOn) sb else null
        if (spaceLangOn) { try { sb.text = com.mgb.keyboard.typing.LangSwipe.spaceLabel(bangla, probhat); sb.contentDescription = com.mgb.keyboard.typing.KeyDesc.spaceDesc(sb.text.toString()) } catch (_: Throwable) { } }
        try {
            val sdh = SpaceDragHelper(resources.displayMetrics.density, { n -> moveCursor(n) }, { spaceAction() }, { v -> feedback(v) }, com.mgb.keyboard.typing.TypingLevels.stepDp(prefs.int("cursor_speed", com.mgb.keyboard.typing.TypingLevels.CS_DEFAULT)))
            if (spaceLangOn) sdh.attachLang(sb, { n -> swipeLang(n) }, { v -> try { v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) } catch (_: Throwable) { } },
                { v -> langBubble(v) }, { try { KeyPopup.hide() } catch (_: Throwable) { } },
                { c -> endLangSwipe(c) }, { try { com.mgb.keyboard.typing.LangSwipe.stepDp(prefs.int("sp_step", com.mgb.keyboard.typing.LangSwipe.STEP_DEFAULT)) } catch (_: Throwable) { com.mgb.keyboard.typing.LangSwipe.STEP_DP } },
                onSlide = { p, fin -> try { (sb as? SlideButton)?.let { if (fin) it.release(true) else it.follow(com.mgb.keyboard.typing.SpacePlan.slidePx(p, it.width.toFloat(), resources.displayMetrics.density)) } } catch (_: Throwable) { } }) else sdh.attach(sb)
        } catch (_: Throwable) { }
        return sb
    }

    private val customHost = object : CustomHost {
        override fun newKey(label: String, weight: Float, pct: Int, onClick: () -> Unit): Button {
            val b = key(label, weight) { onClick() }
            if (pct != 100) (b.layoutParams as LinearLayout.LayoutParams).height = dp(keyDp() * pct / 100)
            return b
        }
        override fun styleLetter(b: Button) {
            try { val lp = prefs.int("letter_pct", -1); if (com.mgb.keyboard.typing.SizePct.letterValid(lp)) b.textSize = com.mgb.keyboard.typing.SizePct.letterSp(lp) } catch (_: Throwable) { }
            try { if (prefs.bool("letter_bold", false)) b.setTypeface(b.typeface, android.graphics.Typeface.BOLD) } catch (_: Throwable) { }
        }
        override fun gapView(weight: Float, pct: Int): View {
            val v = View(this@MgbIme)
            v.isClickable = false
            try { v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } catch (_: Throwable) { }
            v.layoutParams = LinearLayout.LayoutParams(0, dp(keyDp() * pct / 100), weight)
            return v
        }
        override fun tapChar(k: com.mgb.keyboard.layout.KeyDef, layer: String) {
            if (layer == "nr" || layer.startsWith("bot")) {   // v0.17.19 (L3): bot / bot_av / bot_pb; v0.17.6: number row / bottom row = finish the word, then type (same as the classic keys)
                commitWord()
                val o = k.out[0]
                val t = if (layer == "nr") numCustom(o) else com.mgb.keyboard.layout.LayoutRoute.mapDot(k.id, o, bangla && !latinOnly, dandaDot())
                if (t.isNotEmpty()) typeText(t)
                return
            }
            val t0 = k.out[0]
            try { if (t0.length == 1 && t0[0] in 'a'..'z' && pcState.isPc() && pcState.meta() != 0) { pcSend(KeyEvent.KEYCODE_A + (t0[0] - 'a'), 0); return } } catch (_: Throwable) { }   // PC mode: Ctrl / Alt + letter
            val sh = shift
            val s = if (sh) k.shiftOut() else t0
            if (s.isEmpty()) return
            if (sh && s != t0) { shiftSt.typed(); refreshLetters() }   // caps lock stays, one-shot shift ends (only when shift changed the output)
            when (layer) {   // v0.17.6: same three meanings as onLetter
                "av" -> if (phoneticOn() && com.mgb.keyboard.layout.LayoutRoute.avBuffer(s)) { buf.append(s); renderWord() } else { commitWord(); typeText(s) }
                "pb" -> { commitWord(); typeText(s) }
                else -> typeText(s)
            }
        }
        override fun shiftOn(): Boolean = shiftSt.isShift() || shiftSt.isCaps()   // v0.17.47 (P4)
        override fun typeExtra(k: com.mgb.keyboard.layout.KeyDef, s: String) {
            if (s.startsWith("@")) { atAction(s); return }
            val s2 = if (shiftOn()) com.mgb.keyboard.layout.LpAccents.shifted(s) else s   // v0.17.47 (P4): accent letters follow Shift
            commitWord(); typeText(com.mgb.keyboard.layout.LayoutRoute.mapDot(k.id, s2, bangla && !latinOnly, dandaDot()))
        }
        override fun dynLabel(k: com.mgb.keyboard.layout.KeyDef, layer: String, base: String): String {
            if (layer == "nr") return if (com.mgb.keyboard.layout.LayoutRoute.isDigit(base)) numDigit(base[0]) else base
            if (layer.startsWith("bot")) return com.mgb.keyboard.layout.LayoutRoute.dotLabel(k.id, base, bangla, bangla && !latinOnly, dandaDot())   // v0.17.18 (L1)
            return base
        }
        override fun actionKey(k: com.mgb.keyboard.layout.KeyDef, pct: Int): Button? {
            fun hgt(b: Button): Button { if (pct != 100) (b.layoutParams as LinearLayout.LayoutParams).height = dp(keyDp() * pct / 100); return b }
            if (com.mgb.keyboard.typing.PcActions.valid(k.action)) {   // v0.17.50 (PC2): PC keys as layout keys (modifiers are sticky via PcState; Del / PgUp / PgDn / arrows repeat while held)
                val pa = k.action
                val lab = if (k.label[0].isNotEmpty()) k.label[0] else com.mgb.keyboard.typing.PcActions.label(pa)
                val code = com.mgb.keyboard.typing.PcActions.keyCode(pa)
                val chipIdx = com.mgb.keyboard.typing.PcActions.chipIndex(pa)   // v0.17.51 (PC3): shortcut chip n
                val pb: Button = if (pa == com.mgb.keyboard.typing.PcActions.MORE) {
                    key(lab, k.weight) { showPanel("pcmore") }   // v0.17.51 (PC3)
                } else if (pa == com.mgb.keyboard.typing.PcActions.NUM) {
                    key(lab, k.weight) { showPanel("pcnum") }   // v0.17.51 (PC3)
                } else if (chipIdx >= 0) {
                    key(lab, k.weight) {   // v0.17.51 (PC3): chord of the chip (pref pc_chips_list) + any sticky modifier that is on
                        try {
                            val ch = com.mgb.keyboard.typing.PcChord.chips(prefs.str("pc_chips_list", "")).getOrNull(chipIdx)
                            if (ch != null) pcSend(ch.code, com.mgb.keyboard.typing.PcKeyPlan.legacyMeta(ch.mods))
                        } catch (_: Throwable) { }
                    }
                } else if (code > 0) {
                    val kb = key(lab, k.weight) { if (!com.mgb.keyboard.typing.PcActions.isRepeat(pa)) pcSend(code, 0) }
                    if (com.mgb.keyboard.typing.PcActions.isRepeat(pa)) PcHold.attach(kb, code, pcIo)
                    kb
                } else {
                    val mb = key(lab, k.weight) { pcTapMod(pa) }
                    pcLayerMods[pa] = mb
                    mb
                }
                pb.textSize = com.mgb.keyboard.typing.PcActions.textSp(pa)
                val res = fn(hgt(pb))
                pcRefresh()
                return res
            }
            when (k.action) {   // same look as the classic keys: these are NOT passed through fn()
                "space" -> return hgt(customSpaceKey(k))
                "globe" -> return hgt(JabraIcons.putThemed(this@MgbIme, key("\uD83C\uDF10", k.weight) { commitWord(); switcher.globe() }, "globe"))
                "voice" -> return hgt(JabraIcons.putThemed(this@MgbIme, key("\uD83C\uDFA4", k.weight) { commitWord(); switcher.voice() }, "mic"))
                "emoji" -> return hgt(JabraIcons.putThemed(this@MgbIme, key("\u263A", k.weight) { emojiPanel.reset(); showPanel("emoji") }, "emoji"))
            }
            val b: Button = when (k.action) {
                "shift" -> {
                    val sb = JabraIcons.putThemed(this@MgbIme, key("\u21E7", k.weight) { if (!shiftCaseSel()) { shiftSt.tap(android.os.SystemClock.uptimeMillis()); refreshLetters() } }, "shift")
                    customShiftBtns.add(sb); sb
                }
                "backspace" -> {
                    val bk = JabraIcons.putThemed(this@MgbIme, key("\u232B", k.weight) { onBackspace() }, "back")
                    try { if (prefs.bool("bs_repeat", true)) RepeatKeyHelper({ onBackspace() }, { v -> feedback(v) }, if (prefs.bool("bs_word", true)) ({ onBackspaceWord() }) else null).attach(bk) } catch (_: Throwable) { }
                    bk
                }
                "enter" -> enterIcon(key("\u23CE", k.weight) { commitWord(); doEnter() })   // v0.17.70 (S4): search icon when the field asks for Search
                "sym" -> {
                    val sk = key(if (k.label[0].isNotEmpty()) k.label[0] else "?123", k.weight) { showPanel("symbols") }
                    try { JabraLongPress.attach(sk, prefs) { pickKeyboard() } } catch (_: Throwable) { }
                    KeyDots.attach(sk, prefs)
                    sk
                }
                "lang" -> {   // v0.17.6: long-press = Avro <-> Probhat, "..." mark, like the classic EN key
                    val lb = key(langLabel(), k.weight) { toggleLang() }
                    try { JabraLongPress.attach(lb, prefs) { switchBnLayout() } } catch (_: Throwable) { }
                    KeyDots.attach(lb, prefs)
                    customLangBtn = lb; lb
                }
                "tab" -> JabraIcons.putThemed(this@MgbIme, key("Tab", k.weight) { padSend(KeyEvent.KEYCODE_TAB, 0) }, "tab")   // v0.17.7 (K5b)
                "undo" -> key("\u21B6", k.weight) { atAction("@undo") }
                "redo" -> key("\u21B7", k.weight) { atAction("@redo") }
                "clip" -> JabraIcons.putThemed(this@MgbIme, key("\u2398", k.weight) { openClipboard() }, "clip")
                "comma", "period" -> {   // plain text keys; the classic ',' / '.' keys of the default layout are CHAR keys and do not come here
                    val ch = if (k.action == "comma") "," else "."
                    key(if (k.label[0].isNotEmpty()) k.label[0] else ch, k.weight) { commitWord(); typeText(ch) }
                }
                else -> return null   // combo (PC-mode keys) is not built yet: the key stays inert
            }
            return if (k.action == "comma" || k.action == "period") hgt(b) else fn(hgt(b))
        }
        override fun feedbackAt(v: View) { this@MgbIme.feedback(v) }
    }

    /** v0.17.5 (K5a.1) / v0.17.7 (K5b): swipe / long-press @actions = the whole whitelist (layout/ActionPlan.AT_DONE, checked by ActionPlanTest). */
    private fun atAction(a: String) {
        try {
            when (a) {
                "@tab" -> padSend(KeyEvent.KEYCODE_TAB, 0)
                "@undo" -> padSend(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)   // same as the toolbar undo
                "@redo" -> padSend(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
                "@paste" -> editAction("paste")
                "@copy" -> editAction("copy")
                "@cut" -> editAction("cut")
                "@selall" -> editAction("all")
                "@left" -> moveCursor(-1)
                "@right" -> moveCursor(1)
                "@home" -> padSend(KeyEvent.KEYCODE_MOVE_HOME, 0)
                "@end" -> padSend(KeyEvent.KEYCODE_MOVE_END, 0)
                "@del_word" -> { commitWord(); onBackspaceWord() }
                "@sym" -> showPanel("symbols")
                "@emoji" -> { try { emojiPanel.reset() } catch (_: Throwable) { }; showPanel("emoji") }   // v0.17.6: same as the classic "," long-press
                "@clip" -> showPanel("clipboard")
                "@lang" -> toggleLang()
                "@caps" -> { if (!shiftCaseSel()) { shiftSt.tap(android.os.SystemClock.uptimeMillis()); refreshLetters() } }
                else -> { }
            }
        } catch (_: Throwable) { }
    }

    /** v0.36.1: Shift tap with SELECTED text = cycle the case (small -> First Big -> ALL BIG -> small), the selection stays. true = handled; false (no selection / nothing to change / any problem) = the normal Shift tap. */
    private fun shiftCaseSel(): Boolean {
        try {
            val ic = currentInputConnection ?: return false
            val sel = ic.getSelectedText(0)?.toString() ?: return false
            if (sel.isEmpty()) return false
            val out = com.mgb.keyboard.typing.SelCase.next(sel)
            if (out == sel) return false
            val et = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
            val start = if (et != null) minOf(et.selectionStart, et.selectionEnd) + et.startOffset else -1
            ic.beginBatchEdit()
            ic.commitText(out, 1)
            if (start >= 0) ic.setSelection(start, start + out.length)   // keep it selected so the next tap goes on
            ic.endBatchEdit()
            return true
        } catch (_: Throwable) { return false }
    }

    private fun relabelLetters() {
        val pb = probhatOn()
        letterKeys.forEach { b ->
            val c = (b.tag as? Char) ?: return@forEach
            val nt = if (pb) pbLabel(if (shift) c.uppercaseChar() else c)
                     else if (shift) c.uppercase() else c.toString()
            if (!nt.contentEquals(b.text)) b.text = nt   // v0.6.1: no relayout when the label is already right
        }
        relabelNumbers()   // v0.9.4 (R4)
        relabelPbExtras(pb)   // v0.9.10.3: extra Probhat keys inside the letter rows (no separate vowel row, so no blank row)
        try { refreshCustomRows() } catch (_: Throwable) { }   // v0.17.5 (K5a.1)
        try { shiftVisual() } catch (_: Throwable) { }   // v0.0.9
        refreshHints()   // v0.1.6: hint labels follow the language / layout
    }

    /** v0.10.25: free space at the side of the home row (a..l). Not clickable, so GapRow sends a finger-down here to the nearest key ("a" or "l").
     *  Width = half a key in English / Avro (same key width as the row above); GONE in Probhat (the home row has 10 keys there). Rules: typing/RowGap.java. */
    private fun homeGapView(): View {
        val v = View(this)
        v.isClickable = false
        try { v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } catch (_: Throwable) { }
        val w = com.mgb.keyboard.typing.RowGap.side(true, com.mgb.keyboard.typing.RowGap.homeKeys(false))
        v.layoutParams = LinearLayout.LayoutParams(0, dp(keyDp()), w)
        v.visibility = if (com.mgb.keyboard.typing.RowGap.side(true, com.mgb.keyboard.typing.RowGap.homeKeys(probhatOn())) > 0f) View.VISIBLE else View.GONE
        homeGaps.add(v)
        return v
    }

    /** v0.9.10.3: adds one Probhat-only key ({normal, shift}) to a letter row. It is GONE in English / Avro, so those rows are unchanged. */
    private fun pbExtra(r: LinearLayout, pair: Array<String>) {
        val b = key("", 1f) { onPbExtra(pair) }
        try { val lp = prefs.int("letter_pct", -1); if (com.mgb.keyboard.typing.SizePct.letterValid(lp)) b.textSize = com.mgb.keyboard.typing.SizePct.letterSp(lp) } catch (_: Throwable) { }
        try { if (prefs.bool("letter_bold", false)) b.setTypeface(b.typeface, android.graphics.Typeface.BOLD) } catch (_: Throwable) { }
        val pb = probhatOn()
        b.text = pbExtraLabel(if (pb && shift) pair[1] else pair[0])
        b.visibility = if (pb) View.VISIBLE else View.GONE
        try { pbExtraSwipe(b, pair) } catch (_: Throwable) { }   // v0.17.70 (S3): classic path ঞ / ৎ (swipe up or hold)
        pbExtraKeys.add(Pair(b, pair))
        r.addView(b)
    }

    /** v0.17.70 (S3): swipe up (or hold) on ৃ types ঞ, on ্ types ৎ in the classic Probhat path (the custom path already has it). Normal tap unchanged. */
    private fun pbExtraSwipe(b: Button, pair: Array<String>) {
        var up: String? = null
        for (sw in ProbhatLayout.EXTRA_SWIPE_UP) if (sw[0] == pair[0]) up = sw[1]
        val ch = up ?: return
        if (!ridmikOn()) return
        val need = dp(22).toFloat()
        var downY = 0f
        b.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { downY = ev.y; false }
                android.view.MotionEvent.ACTION_UP -> {
                    if (downY - ev.y > need && probhatOn()) {
                        v.isPressed = false
                        try { feedback(v) } catch (_: Throwable) { }
                        commitWord(); typeText(ch)
                        true
                    } else false
                }
                else -> false
            }
        }
        b.setOnLongClickListener { if (probhatOn()) { try { feedback(it) } catch (_: Throwable) { }; commitWord(); typeText(ch); true } else false }
    }

    private fun onPbExtra(pair: Array<String>) {
        commitWord()
        val s = if (shift) pair[1] else pair[0]
        if (shift) { shiftSt.typed(); refreshLetters() }
        typeText(s)
    }

    private fun relabelPbExtras(pb: Boolean) {
        try {   // v0.10.25: home row gap only while the Probhat extra key is hidden. v0.10.27: pb_home_gap ON = Probhat also gets the left gap and its extra key is half width at the right (no key lost)
            val gapOn = prefs.bool("pb_home_gap", false)
            val rg = homeGaps.size > 0   // gaps exist only while row_gap is ON
            if (rg) {
                val lv = if (com.mgb.keyboard.typing.BottomPlan.leftGapShown(pb, gapOn, true)) View.VISIBLE else View.GONE
                val rv = if (com.mgb.keyboard.typing.BottomPlan.rightGapShown(pb, true)) View.VISIBLE else View.GONE
                if (homeGaps[0].visibility != lv) homeGaps[0].visibility = lv
                if (homeGaps.size > 1 && homeGaps[1].visibility != rv) homeGaps[1].visibility = rv
            }
            val kw = com.mgb.keyboard.typing.BottomPlan.pbKeyWeight(pb, gapOn, rg)
            pbExtraKeys.forEach { (b, pair) ->
                if (ProbhatLayout.EXTRA_ROW2.isNotEmpty() && pair === ProbhatLayout.EXTRA_ROW2[0]) { val lp = b.layoutParams as LinearLayout.LayoutParams; if (lp.weight != kw) { lp.weight = kw; b.layoutParams = lp } }
            }
        } catch (_: Throwable) { }
        pbExtraKeys.forEach { (b, pair) ->
            val v = if (pb) View.VISIBLE else View.GONE
            if (b.visibility != v) b.visibility = v
            val nt = pbExtraLabel(if (pb && shift) pair[1] else pair[0])
            if (!nt.contentEquals(b.text)) b.text = nt
        }
    }

    private fun extrasRowView(): LinearLayout {
        val r = row()
        ProbhatLayout.EXTRAS.forEach { s ->
            val k = key(ProbhatLayout.extraLabel(s), 1f) { commitWord(); typeText(s) }
            (k.layoutParams as LinearLayout.LayoutParams).height = dp(38)
            r.addView(k)
        }
        r.visibility = extrasVis(probhatOn())   // v0.9.7 (V2)
        extrasRow = r
        return r
    }

    /** v0.9.7 (V2): visibility of the Probhat extra row. h_lock ON (default) = INVISIBLE (space kept) while Probhat can be chosen, so the keyboard height is the same in English / Avro / Probhat. OFF = v0.9.5 (GONE). Any problem = v0.9.5 rule. */
    private fun extrasVis(pb: Boolean): Int = try {
        when (com.mgb.keyboard.typing.HeightLock.mode(prefs.bool("h_lock", true), pb, prefs.bool("lang_probhat_on", true))) {
            com.mgb.keyboard.typing.HeightLock.VISIBLE -> View.VISIBLE
            com.mgb.keyboard.typing.HeightLock.INVISIBLE -> View.INVISIBLE
            else -> View.GONE
        }
    } catch (_: Throwable) { if (pb) View.VISIBLE else View.GONE }

    private fun langLabel(): String = if (!bangla) "EN" else (try { com.mgb.keyboard.typing.LangNames.keyLabel(probhat) } catch (_: Throwable) { if (probhat) "প্রভা" else "বাং" })   // v0.16.2: names from LangNames (old text = fallback)

    /** After the language / layout changed: refresh the key captions and letter labels. */
    private fun afterLangChange() {   // v0.9.10 (V5): timing wrapper, body unchanged below
        val ps = KeyCfg.pStart()
        try { afterLangChange0() } finally { KeyCfg.pEnd(com.mgb.keyboard.typing.KeyTiming.LANG, ps) }
    }

    private fun afterLangChange0() {
        try { sg.schedule() } catch (_: Throwable) { }   // v0.10.1 (G2): other language = other word list
        langBtn?.text = langLabel()
        try { if (prefs.bool("space_lang", false)) { spaceBtn?.text = com.mgb.keyboard.typing.LangSwipe.spaceLabel(bangla, probhat); spaceBtn?.contentDescription = com.mgb.keyboard.typing.KeyDesc.spaceDesc(spaceBtn?.text?.toString()) } } catch (_: Throwable) { }   // v0.8.9; v0.10.20 spoken name
        dandaBtn?.text = if (bangla) "।" else "?"
        try { val pb = periodBtn; if (pb != null) { val t = com.mgb.keyboard.layout.LayoutRoute.dotLabel(dandaDot(), bangla && !latinOnly); pb.text = t; val d = com.mgb.keyboard.typing.KeyDesc.describe(t); if (d != null) pb.contentDescription = d } } catch (_: Throwable) { }   // v0.17.18 (L1)
        refreshLetters()
        try { container?.post { checkRule() } } catch (_: Throwable) { }   // v0.17.17 (K13): a language rule may pick another layout (posted: never rebuild under a finger)
    }

    /** Long-press on the language key: switch Bangla layout Avro <-> Probhat (and turn Bangla on). */
    private fun switchBnLayout() {
        commitWord()
        try { applyLang(com.mgb.keyboard.typing.LangOrder.longPress(bangla, probhat, prefs.bool("lang_avro_on", true), prefs.bool("lang_probhat_on", true))); return } catch (_: Throwable) { }   // v0.5.0: rules in typing/LangOrder.java (defaults = old behaviour); any problem = old code below
        probhat = !probhat
        prefs.setStr("bn_layout", if (probhat) "probhat" else "avro")
        bangla = true
        try { getSharedPreferences("jabra", MODE_PRIVATE).edit().putBoolean("bangla", true).apply() } catch (_: Throwable) { }
        afterLangChange()
    }

    /** The settings panel changed "bn_layout": follow it. */
    private fun applyLayoutPref() {
        commitWord()
        probhat = prefs.str("bn_layout", "avro") == "probhat"
    }

    // ---------- v0.0.5: panels, height, haptic, space-drag ----------

    private fun keyDp(): Int = try { prefs.keyHeightDp(JabraPrefs.isLand(this)) } catch (_: Throwable) { 48 }

    private var fbTone: android.media.ToneGenerator? = null

    /** Fix: haptic / sound used to follow the phone's "touch feedback / touch sounds" system switches, so with those OFF nothing happened.
     *  Now: Vibrate uses the Vibrator directly (VIBRATE permission), Sound plays the system click or, if the system click is OFF, a short tone. */
    private val keyCfg by lazy { KeyCfg(this) }   // v0.6.0

    /** v0.6.0: fast path = cached flags + one Vibrator lookup. Any problem (cache null / throws) = feedbackOld(), the exact v0.5.9 code. */
    private fun feedback(v: View) {
        val c = try { keyCfg.get() } catch (_: Throwable) { null }
        if (c == null) { feedbackOld(v); return }
        try {
            if (c.haptic) {
                var done = false
                try { if (c.hapticNative) { v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP, android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING or android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING); done = true } } catch (_: Throwable) { }   // v0.9.1: system key tap (strength level ignored)
                try {
                    val vb = if (done) null else keyCfg.vibrator()
                    if (vb != null) {
                        if (android.os.Build.VERSION.SDK_INT >= 26) vb.vibrate(android.os.VibrationEffect.createOneShot(c.hapticMs, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                        else @Suppress("DEPRECATION") vb.vibrate(c.hapticMs)
                        done = true
                    }
                } catch (_: Throwable) { }
                if (!done) {
                    try {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP,
                            android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING or android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                    } catch (_: Throwable) { }
                }
            }
            if (c.sound) soundFx()
        } catch (_: Throwable) { feedbackOld(v) }
    }

    /** Sound part, same logic as v0.5.9 (only runs when Sound is ON). */
    private fun soundFx() {
        try {
            val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
            val sysOn = try { android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1 } catch (_: Throwable) { true }
            if (sysOn) am.playSoundEffect(android.media.AudioManager.FX_KEYPRESS_STANDARD)
            else {
                if (fbTone == null) fbTone = android.media.ToneGenerator(android.media.AudioManager.STREAM_SYSTEM, 60)
                fbTone?.startTone(android.media.ToneGenerator.TONE_CDMA_PIP, 25)
            }
        } catch (_: Throwable) { }
    }

    private fun feedbackOld(v: View) {   // v0.5.9 body, unchanged
        if (prefs.bool("haptic", true)) {
            var done = false
            val hMs = try { com.mgb.keyboard.typing.TypingLevels.hapticMs(prefs.int("haptic_lv", com.mgb.keyboard.typing.TypingLevels.HAPTIC_DEFAULT)).toLong() } catch (_: Throwable) { 18L }   // v0.5.2: strength (default Medium = 18 ms = old)
            try {
                @Suppress("DEPRECATION")
                val vb = getSystemService(VIBRATOR_SERVICE) as? android.os.Vibrator
                if (vb != null && vb.hasVibrator()) {
                    if (android.os.Build.VERSION.SDK_INT >= 26) vb.vibrate(android.os.VibrationEffect.createOneShot(hMs, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                    else @Suppress("DEPRECATION") vb.vibrate(hMs)
                    done = true
                }
            } catch (_: Throwable) { }
            if (!done) {
                try {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP,
                        android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING or android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
                } catch (_: Throwable) { }
            }
        }
        if (prefs.bool("sound", false)) {
            try {
                val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
                val sysOn = try { android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1 } catch (_: Throwable) { true }
                if (sysOn) am.playSoundEffect(android.media.AudioManager.FX_KEYPRESS_STANDARD)
                else {
                    if (fbTone == null) fbTone = android.media.ToneGenerator(android.media.AudioManager.STREAM_SYSTEM, 60)
                    fbTone?.startTone(android.media.ToneGenerator.TONE_CDMA_PIP, 25)
                }
            } catch (_: Throwable) { }
        }
    }

    // ---------- v0.1.2: PC mode ----------
    private val pcIo = object : PcIo {
        override fun sendKey(code: Int, extraMeta: Int) { this@MgbIme.pcSend(code, extraMeta) }
        override fun edit(kind: String) { this@MgbIme.editAction(kind) }
        override fun feedback(v: View) { this@MgbIme.feedback(v) }
        override fun keyDp(): Int = this@MgbIme.keyDp()
        override fun holdStart(code: Int) { this@MgbIme.pcHoldStart(code) }   // v0.17.49 (PC1)
        override fun holdRepeat(code: Int, n: Int) { this@MgbIme.pcHoldRepeat(code, n) }   // v0.17.49
        override fun holdEnd() { this@MgbIme.pcHoldEnd() }   // v0.17.49
        override fun modTouched() { this@MgbIme.pcArmIdle() }   // v0.17.49
    }

    /** Key down + up with the sticky Ctrl / Alt / Shift / Win (a once-modifier ends after this key). v0.17.49 (PC1): real modifier events (pref pc_real_mods, default ON; OFF = meta bits only like before). */
    private fun pcSend(code: Int, extraMeta: Int) {
        commitWord()
        val ic = currentInputConnection ?: return
        val mods = pcState.mods() or com.mgb.keyboard.typing.PcKeyPlan.modsFromMeta(extraMeta)
        val real = try { prefs.bool("pc_real_mods", true) } catch (_: Throwable) { true }
        val pcAcc = InputSafe.pcKey(ic, code, mods, real)   // v0.17.49: keyCombo -> key (meta bits) -> context menu (Ctrl+A/C/V/X/Z)
        try { com.mgb.keyboard.typing.PcLog.sent(code, mods, real && mods != 0, pcAcc) } catch (_: Throwable) { }   // v0.17.52 (PC4): key test page log (only while the page is open)
        pcState.keySent()
        pcRefresh()   // v0.17.50 (PC2): PC rows + layer keys
    }

    // ---------- v0.17.49 (PC1): hold-repeat + stuck-modifier guard ----------
    private var pcHeld = false
    private var pcHeldCode = 0
    private var pcHeldMods = 0
    private var pcHeldReal = true
    private var pcHeldPlain = false   // true = first event was refused: every repeat is a plain down + up (old behaviour)
    private var pcLastPkg: String? = null
    private val pcIdleHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val pcIdleTick = object : Runnable {
        override fun run() {
            try {
                if (pcState.expireOnce(android.os.SystemClock.uptimeMillis(), 8000L)) pcRefresh()
                if (pcState.hasOnce()) pcIdleHandler.postDelayed(this, 1000L)
            } catch (_: Throwable) { }
        }
    }

    // ---------- v0.17.50 (PC2): PC rows as a layout layer ----------
    private val pcLayerMods = HashMap<String, Button>()   // pc_ctrl / pc_alt / pc_shift / pc_win -> the key of the layer (rebuilt with the keyboard)

    /** Same colours as the PC rows and Shift: ONCE light blue, LOCK dark blue, off = theme key colour. */
    private fun pcRefresh() {
        try { pcRows?.refresh() } catch (_: Throwable) { }
        try {
            for ((a, b) in pcLayerMods) {
                val lv = when (a) { "pc_ctrl" -> pcState.ctrl(); "pc_alt" -> pcState.alt(); "pc_shift" -> pcState.shift(); else -> pcState.win() }
                b.backgroundTintList = when (lv) {
                    com.mgb.keyboard.typing.PcState.LOCK -> android.content.res.ColorStateList.valueOf(Color.parseColor("#2271B1"))
                    com.mgb.keyboard.typing.PcState.ONCE -> android.content.res.ColorStateList.valueOf(Color.parseColor("#9CC3E6"))
                    else -> (try { JabraThemes.keyTint(prefs) } catch (_: Throwable) { null })
                }
            }
        } catch (_: Throwable) { }
    }

    private fun pcTapMod(a: String) {
        try {
            val now = android.os.SystemClock.uptimeMillis()
            when (a) { "pc_ctrl" -> pcState.tapCtrl(now); "pc_alt" -> pcState.tapAlt(now); "pc_shift" -> pcState.tapShift(now); "pc_win" -> pcState.tapWin(now) }
            pcRefresh()
            pcArmIdle()
        } catch (_: Throwable) { }
    }

    /** A modifier was tapped: a ONCE modifier that nobody uses ends after 8 s. */
    private fun pcArmIdle() {
        try { pcIdleHandler.removeCallbacks(pcIdleTick); if (pcState.hasOnce()) pcIdleHandler.postDelayed(pcIdleTick, 1000L) } catch (_: Throwable) { }
    }

    private fun pcHoldStart(code: Int) {
        try {
            commitWord()
            pcHoldEnd()
            val ic = currentInputConnection ?: return
            pcHeldMods = pcState.mods()
            pcHeldReal = prefs.bool("pc_real_mods", true) && pcHeldMods != 0
            pcHeldCode = code
            pcHeldPlain = false
            if (pcHeldMods == 0) {
                pcHeld = InputSafe.holdDown(ic, code, 0, false)
                if (!pcHeld) { pcHeldPlain = true; pcHeld = InputSafe.key(ic, code, 0) }
            } else {
                pcHeld = InputSafe.holdDown(ic, code, pcHeldMods, pcHeldReal)
                if (!pcHeld) { pcHeldPlain = true; pcHeld = InputSafe.pcKey(ic, code, pcHeldMods, false) }
            }
            try { com.mgb.keyboard.typing.PcLog.hold(code, pcHeldMods, pcHeld) } catch (_: Throwable) { }   // v0.17.52 (PC4)
            pcState.keySent()
            pcRefresh()   // v0.17.50 (PC2)
        } catch (_: Throwable) { }
    }

    private fun pcHoldRepeat(code: Int, n: Int) {
        try {
            if (!pcHeld || code != pcHeldCode) return
            val ic = currentInputConnection ?: return
            if (pcHeldPlain) InputSafe.pcKey(ic, code, pcHeldMods, false)
            else InputSafe.holdRepeat(ic, code, pcHeldMods, pcHeldReal, n)
        } catch (_: Throwable) { }
    }

    private fun pcHoldEnd() {
        try {
            if (!pcHeld) return
            pcHeld = false
            if (!pcHeldPlain) InputSafe.holdUp(currentInputConnection, pcHeldCode, pcHeldMods, pcHeldReal)
            pcHeldPlain = false
        } catch (_: Throwable) { }
    }

    /** Stuck-modifier guard: release a held key and clear Ctrl / Alt / Shift / Win (app change, keyboard hidden, input finished, PC mode off). */
    private fun pcResetMods() {
        try { pcHoldEnd() } catch (_: Throwable) { }
        try { pcIdleHandler.removeCallbacks(pcIdleTick) } catch (_: Throwable) { }
        try { if (pcState.mods() != 0) { pcState.clearMods(); pcRefresh() } } catch (_: Throwable) { }
    }

    /** Mode key: one tap = Phone <-> PC (pref pc_mode), then the keyboard is rebuilt. */
    private fun toggleMode() {
        commitWord()
        try { pcResetMods() } catch (_: Throwable) { }   // v0.17.49 (PC1): no modifier / held key survives a mode switch
        pcState.setPc(!prefs.bool("pc_mode", false))
        prefs.setBool("pc_mode", pcState.isPc())
        showLetters()
    }

    /** v0.2.3: one movement key (down + up) with the given meta bits (Shift = extend selection). */
    private fun padSend(code: Int, meta: Int) {
        commitWord()
        val ic = currentInputConnection ?: return
        InputSafe.key(ic, code, meta)   // v0.3.1: same event + soft-keyboard flags
    }

    /**
     * v0.17.36 (M3) + v0.45.1: cursor pad Top / Bottom = start / end of the WHOLE text (Select ON: select from the current position).
     * Stages (each one is CHECKED, a stage that did nothing hands over to the next): (1) the field text from getExtractedText + PadJump
     * + setSelection (text under 100000 chars, was 20000); (2) NEW setSelection hops: Top = position 0, Bottom = hop forward until
     * no text is left after the cursor (works for LONG text and when the app only shows part of the text); (3) Ctrl+Home / Ctrl+End key
     * event (+ Shift when Select is ON, now with the LEFT meta bits) and, if the cursor did not move after 0.2 s, the same with REAL Ctrl / Shift
     * key events. Any problem = nothing happens.
     */
    private fun padJump(top: Boolean, selectOn: Boolean) {
        try {
            commitWord()
            val ic = currentInputConnection ?: return
            val req = android.view.inputmethod.ExtractedTextRequest()
            req.hintMaxChars = 100000
            req.hintMaxLines = 2000
            val ex = try { ic.getExtractedText(req, 0) } catch (_: Throwable) { null }
            val t = ex?.text
            if (ex != null && t != null && ex.selectionStart >= 0 && ex.selectionEnd >= 0 && ex.startOffset == 0 && ex.partialStartOffset < 0 && t.length < 100000) {
                val r = com.mgb.keyboard.typing.PadJump.jump(t.length, ex.selectionStart, ex.selectionEnd, top, selectOn)
                ic.setSelection(r[0], r[1])
                if (padAtEdge(ic, top) != false) return   // v0.45.1: false = the app ignored setSelection -> next stage
            }
            if (padHop(ic, top, selectOn, padAbs(ic, ex))) return
            val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or (if (selectOn) (KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON) else 0)
            val code = if (top) KeyEvent.KEYCODE_MOVE_HOME else KeyEvent.KEYCODE_MOVE_END
            if (!InputSafe.key(ic, code, meta)) return
            pcIdleHandler.postDelayed({ try { padKeyRetry(top, selectOn, code) } catch (_: Throwable) { } }, 200L)
        } catch (_: Throwable) { }
    }

    /** v0.45.1: true = no text before (Top) / after (Bottom) the selection, false = there is text, null = the app does not say. */
    private fun padAtEdge(ic: android.view.inputmethod.InputConnection, top: Boolean): Boolean? {
        return try {
            val s = if (top) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0)
            if (s == null) null else s.length == 0
        } catch (_: Throwable) { null }
    }

    /** v0.45.1: selection (start <= end) in the WHOLE text, or null when the app does not say. API 31+ surrounding text first, then the extracted text. */
    private fun padAbs(ic: android.view.inputmethod.InputConnection, ex: android.view.inputmethod.ExtractedText?): IntArray? {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val st = ic.getSurroundingText(8, 8, 0)
                if (st != null) {
                    val r = com.mgb.keyboard.typing.PadJump.span(st.offset, st.selectionStart, st.selectionEnd)
                    if (r != null) return r
                }
            }
        } catch (_: Throwable) { }
        try {
            if (ex != null) return com.mgb.keyboard.typing.PadJump.span(ex.startOffset, ex.selectionStart, ex.selectionEnd)
        } catch (_: Throwable) { }
        return null
    }

    /** v0.45.1: reach the start / end with setSelection only. true = at the edge (or the app cannot say), false = did not work. */
    private fun padHop(ic: android.view.inputmethod.InputConnection, top: Boolean, selectOn: Boolean, abs: IntArray?): Boolean {
        try {
            if (top) {
                if (selectOn && abs == null) return false   // Select ON needs the far end of the selection
                ic.setSelection(0, if (selectOn) abs!![1] else 0)
                return padAtEdge(ic, true) != false
            }
            if (abs != null && padHopEnd(ic, if (selectOn) abs[0] else abs[1], abs[1], selectOn)) return true
            if (!selectOn) return padHopEnd(ic, 0, 0, false)   // position unknown or wrong: start from 0 and hop down
            return false
        } catch (_: Throwable) { return false }
    }

    /** v0.45.1: move the end of the selection forward until no text is left after it (anchor stays when Select is ON). */
    private fun padHopEnd(ic: android.view.inputmethod.InputConnection, anchor: Int, end0: Int, selectOn: Boolean): Boolean {
        var end = end0
        var i = 0
        while (i < com.mgb.keyboard.typing.PadJump.HOP_MAX) {
            ic.setSelection(if (selectOn) anchor else end, end)
            val after = ic.getTextAfterCursor(com.mgb.keyboard.typing.PadJump.HOP_CHARS, 0) ?: return false
            if (after.length == 0) return true
            end += after.length
            i++
        }
        return false
    }

    /** v0.45.1: 0.2 s after the Ctrl+Home / Ctrl+End key event: the app accepted it but the cursor did not move -> real Ctrl (+ Shift) key events. */
    private fun padKeyRetry(top: Boolean, selectOn: Boolean, code: Int) {
        val ic = currentInputConnection ?: return
        if (padAtEdge(ic, top) != false) return
        InputSafe.keyCombo(ic, code, com.mgb.keyboard.typing.PcKeyPlan.MOD_CTRL or (if (selectOn) com.mgb.keyboard.typing.PcKeyPlan.MOD_SHIFT else 0))
    }

    /**
     * v0.45.3: cursor pad Word keys = Ctrl+Left / Ctrl+Right (+ Shift when Select is ON). Select OFF only: if the app refuses the key, or accepts it but the
     * text around the cursor did not change 0.15 s later, the cursor moves with PadWord + setSelection. Any problem = nothing happens.
     */
    private fun padWord(left: Boolean, selectOn: Boolean) {
        try {
            commitWord()
            val ic = currentInputConnection ?: return
            val code = if (left) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or (if (selectOn) (KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON) else 0)
            val snap = padSnap(ic)
            if (InputSafe.key(ic, code, meta)) {
                if (selectOn || snap.isEmpty()) return
                pcIdleHandler.postDelayed({ try { padWordCheck(left, snap) } catch (_: Throwable) { } }, 150L)
                return
            }
            if (!selectOn) padWordText(ic, left)
        } catch (_: Throwable) { }
    }

    /** v0.51.0: pad key "Backspace Word": a selection = delete it, else one word before the cursor. Same rules as the long-hold word delete. */
    private fun padDelWord() {
        try {
            pendingKind = com.mgb.keyboard.typing.AutoCapGate.E_BACKSPACE
            if (selNowS != selNowE && deleteSelectionNow()) return
            onBackspaceWord()
        } catch (_: Throwable) { }
    }

    /** v0.51.0: pad key forward Delete: a selection = delete it, else the character after the cursor (Delete key; fallback deleteSurroundingText). */
    private fun padDelFwd() {
        try {
            pendingKind = com.mgb.keyboard.typing.AutoCapGate.E_BACKSPACE
            commitWord()
            if (selNowS != selNowE && deleteSelectionNow()) return
            val ic = currentInputConnection ?: return
            if (!InputSafe.key(ic, KeyEvent.KEYCODE_FORWARD_DEL, 0)) ic.deleteSurroundingTextInCodePoints(0, 1)
        } catch (_: Throwable) { }
    }

    /**
     * v0.51.0: numbers for the pad's status line {line, column, selected chars, selected words} (-1 = not known).
     * Whole text (getExtractedText, under 100000 chars) gives everything; otherwise the text around the cursor gives the column and the
     * selection count only. Password fields say nothing. Any problem = null (the pad shows an empty status).
     */
    private fun padInfo(): IntArray? {
        try {
            if (pwdField) return null
            val ic = currentInputConnection ?: return null
            val req = android.view.inputmethod.ExtractedTextRequest()
            req.hintMaxChars = 100000
            req.hintMaxLines = 2000
            val ex = try { ic.getExtractedText(req, 0) } catch (_: Throwable) { null }
            val t = ex?.text
            if (ex != null && t != null && ex.selectionStart >= 0 && ex.selectionEnd >= 0 && ex.startOffset == 0 && ex.partialStartOffset < 0 && t.length < 100000) {
                return com.mgb.keyboard.typing.PadInfo.compute(t, ex.selectionStart, ex.selectionEnd)
            }
            val sel = ic.getSelectedText(0)?.toString() ?: ""
            val before = ic.getTextBeforeCursor(2000, 0)?.toString() ?: return null
            val nl = before.lastIndexOf('\n')
            val col = if (nl >= 0) before.length - nl else if (before.length < 2000) before.length + 1 else com.mgb.keyboard.typing.PadInfo.UNKNOWN
            return intArrayOf(com.mgb.keyboard.typing.PadInfo.UNKNOWN, col, sel.codePointCount(0, sel.length), com.mgb.keyboard.typing.PadInfo.words(sel))
        } catch (_: Throwable) { return null }
    }

    /** v0.45.3: a short fingerprint of the text around the cursor (empty = the app does not say). */
    private fun padSnap(ic: android.view.inputmethod.InputConnection): String {
        return try {
            (ic.getTextBeforeCursor(40, 0)?.toString() ?: "?") + "\u0001" + (ic.getSelectedText(0)?.toString() ?: "") + "\u0001" + (ic.getTextAfterCursor(40, 0)?.toString() ?: "?")
        } catch (_: Throwable) { "" }
    }

    private fun padWordCheck(left: Boolean, snap: String) {
        val ic = currentInputConnection ?: return
        if (padSnap(ic) != snap) return   // it moved: nothing to do
        padWordText(ic, left)
    }

    /** v0.45.3: one word step from the text around the cursor (PadWord rule) + setSelection. */
    private fun padWordText(ic: android.view.inputmethod.InputConnection, left: Boolean) {
        val w = com.mgb.keyboard.typing.PadWord.WINDOW
        val before = ic.getTextBeforeCursor(w, 0)?.toString() ?: return
        val sel = ic.getSelectedText(0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(w, 0)?.toString() ?: return
        var abs = padAbs(ic, null)
        if (abs == null && before.length < w) abs = intArrayOf(before.length, before.length + sel.length)
        if (abs == null) abs = padAbs(ic, try { ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) } catch (_: Throwable) { null })
        val a = abs ?: return
        val base = if (left) before.length else before.length + sel.length
        val np = com.mgb.keyboard.typing.PadWord.step(before + sel + after, base, left)
        val p = a[0] - before.length + np
        if (p < 0) return
        ic.setSelection(p, p)
    }

    /** v0.2.2: what a toolbar item does. Only opens things that already exist (panels, switcher, theme / one-hand cycle). */
    private fun toolbarAction(id: String) {
        try { if (prefs.bool("tb_auto", false)) prefs.setStr("tb_use", com.mgb.keyboard.typing.ToolUsage.count(prefs.str("tb_use", ""), id)) } catch (_: Throwable) { }   // v0.5.4: usage count (only when "Move most used to front" is ON)
        when (id) {
            "clip" -> openClipboard()
            "fmt" -> openFormatter()
            "emoji" -> { emojiPanel.reset(); showPanel("emoji") }
            "numpad" -> showPanel("numpad")
            "sym" -> showPanel("symbols")
            "gear" -> showPanel("settings")
            "size" -> showPanel("size")
            "pad" -> showPanel("pad")
            "vault" -> openVault()   // v0.4.4
            "tt" -> { if (!pwdField) { ttPanel.reset(); showPanel("tt") } }   // v0.4.6 (never in password fields)
            "rp" -> { if (!pwdField) { rpPanel.reset(); showPanel("replace") } }   // v0.24.0 (R1): Find & Replace (never in password fields)
            "profiles" -> { profilePanel.reset(); showPanel("profiles") }   // v0.5.1
            "keymap" -> { keyMapPanel.reset(); showPanel("keymap") }   // v0.16.5
            "undo" -> padSend(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)   // v0.2.7: Ctrl+Z (apps that ignore key events: nothing happens)
            "redo" -> padSend(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)   // v0.2.7: Ctrl+Shift+Z
            "voice" -> { commitWord(); switcher.voice() }
            "globe" -> { commitWord(); switcher.globe() }
            "theme" -> { prefs.setInt("theme", (JabraThemes.index(prefs) + 1) % JabraThemes.ALL.size); showLetters() }
            "onehand" -> { prefs.setInt("onehand", (JabraOneHand.mode(prefs) + 1) % 3); showLetters() }
            else -> editAction(id)
        }
    }

    /** v0.2.1: one key of the custom toolbar (id from typing/ToolbarOrder.java, or "fold"). */
    /** v0.16.6 (X6): toolbar / old edit bar key height in dp (pref tb_hpct, 100 = 36 = old). */
    private fun barH(): Int = try { BarSize.heightDp(prefs.int("tb_hpct", BarSize.DEF)) } catch (_: Throwable) { 36 }

    private fun toolbarKey(id: String): Button? {
        if (id == "fold" && prefs.bool("sg_on", true)) {   // v0.10.1 (G2): with the suggestion row ON this first toolbar key brings the suggestions back
            val bk = key("\u00AB", 1f) { sgTools = false; reshowTop() }   // v0.17.53 (M1)
            bk.textSize = try { BarSize.foldSp(prefs.int("tb_ipct", BarSize.DEF)) } catch (_: Throwable) { 14f }   // v0.16.6 (X6)
            try { ToolTip.attach(bk, prefs) { "Suggestions" } } catch (_: Throwable) { }
            return bk
        }
        if (id == "fold") {
            val folded = prefs.bool("tb_fold", false)
            val f = key(if (folded) "\u00BB" else "\u00AB", 1f) { prefs.setBool("tb_fold", !prefs.bool("tb_fold", false)); reshowTop() }   // v0.17.53 (M1)
            f.textSize = try { BarSize.foldSp(prefs.int("tb_ipct", BarSize.DEF)) } catch (_: Throwable) { 14f }   // v0.16.6 (X6)
            try { ToolTip.attach(f, prefs) { if (prefs.bool("tb_fold", false)) "Unfold toolbar" else "Fold toolbar" } } catch (_: Throwable) { }   // v0.8.8: name tip
            return f
        }
        if (id == "mode") { val mk = modeKey(barH()); try { mk.textSize = BarSize.textSp(prefs.int("tb_ipct", BarSize.DEF)) } catch (_: Throwable) { }; attachEdit(mk, Toolbar.title("mode")); return mk }   // v0.2.7
        if (id == "hpause") { val hk = histPauseKey(); if (hk != null) return hk }   // v0.23.0 (H3): typing history Pause key (any problem = the normal key below)
        val k = key(Toolbar.label(id), 1f) { toolbarAction(id) }   // v0.2.2
        JabraIcons.putThemed(this, k, Toolbar.icon(id))
        k.textSize = try { BarSize.textSp(prefs.int("tb_ipct", BarSize.DEF)) } catch (_: Throwable) { 12f }   // v0.16.6 (X6): 100 = 12 sp
        attachEdit(k, Toolbar.title(id))   // v0.2.7: hold 1.5 s = Edit shortcut; v0.8.8: hold 0.3 s = name tip
        return k
    }

    /**
     * v0.23.0 (H3): toolbar item "hpause" (an extra, OFF until turned on in Edit toolbar). Label = state (H + filled circle = saving, pause sign = paused, empty circle = history OFF).
     * Tap while saving = pause 1 hour (resumes by itself); tap while paused = resume now. A small bubble says why / what (HistPause.tip, uses the reason of the open field).
     * History OFF: the tap only shows the bubble. Returns null on any problem.
     */
    private var histPick: android.widget.PopupWindow? = null

    /** v0.23.0 (H3): small bubble above the H key with 3 chips (15 min / 1 hour / 1 day). Returns false when it could not be shown. */
    private fun histShowPicker(anchor: Button, after: () -> Unit): Boolean = try {
        try { histPick?.dismiss() } catch (_: Throwable) { }
        histPick = null
        val d = resources.displayMetrics.density
        val txt = try { JabraTokens.btnText(prefs) } catch (_: Throwable) { null } ?: Color.parseColor("#222222")
        val fill = try { JabraTokens.btnFill(prefs) } catch (_: Throwable) { null } ?: Color.WHITE
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding((8 * d).toInt(), (6 * d).toInt(), (8 * d).toInt(), (8 * d).toInt())
        val bg = android.graphics.drawable.GradientDrawable()
        bg.setColor(JabraTokens.withAlpha(fill, 0xF2))
        bg.setStroke((1 * d).toInt().coerceAtLeast(1), JabraTokens.withAlpha(txt, 0x55))
        bg.cornerRadius = 14 * d
        box.background = bg
        val title = android.widget.TextView(this)
        title.text = com.mgb.keyboard.hist.HistPause.pickTitle()
        title.textSize = 11f
        title.setTextColor(JabraTokens.withAlpha(txt, 0xB0))
        title.gravity = android.view.Gravity.CENTER
        title.setPadding(0, 0, 0, (4 * d).toInt())
        box.addView(title)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val cur = HistStore.pauseLevel(prefs)
        for (i in com.mgb.keyboard.hist.HistPause.NAMES.indices) {
            val chip = android.widget.TextView(this)
            chip.text = com.mgb.keyboard.hist.HistPause.NAMES[i]
            chip.textSize = 14f
            chip.gravity = android.view.Gravity.CENTER
            chip.setTextColor(if (i == cur) fill else txt)
            val cb = android.graphics.drawable.GradientDrawable()
            cb.setColor(if (i == cur) txt else JabraTokens.withAlpha(txt, 0x22))
            cb.cornerRadius = 20 * d
            chip.background = cb
            chip.setPadding((14 * d).toInt(), (9 * d).toInt(), (14 * d).toInt(), (9 * d).toInt())
            chip.minimumHeight = (40 * d).toInt()
            chip.setOnClickListener {
                try { histPick?.dismiss() } catch (_: Throwable) { }
                histPick = null
                try { HistStore.pauseTap(this, prefs, i) } catch (_: Throwable) { }
                try { after() } catch (_: Throwable) { }
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins((3 * d).toInt(), 0, (3 * d).toInt(), 0)
            row.addView(chip, lp)
        }
        box.addView(row)
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val w = box.measuredWidth
        val h = box.measuredHeight
        val pw = android.widget.PopupWindow(box, w, h, false)
        pw.isTouchable = true
        pw.isFocusable = false
        ToolTip.inScreen(pw)
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val sw = resources.displayMetrics.widthPixels
        pw.showAtLocation(anchor, android.view.Gravity.NO_GRAVITY, com.mgb.keyboard.typing.TipPlace.x(loc[0], anchor.width, w, sw), com.mgb.keyboard.typing.TipPlace.y(loc[1], h, (6 * d).toInt()))
        histPick = pw
        anchor.postDelayed({ try { if (histPick === pw) { pw.dismiss(); histPick = null } } catch (_: Throwable) { } }, 5000L)
        true
    } catch (_: Throwable) { false }

    /**
     * v0.23.0 (H3): toolbar item "hpause" (an extra, OFF until turned on in Edit toolbar). Label = state (H + filled circle = saving, pause sign = paused, empty circle = history OFF).
     * Tap while saving = a small picker bubble: 15 min / 1 hour / 1 day (the length used last is marked); tap while paused = resume now. When the time is over saving starts again by itself.
     * A bubble says what happened / WHY nothing is saved here (HistPause.tip, uses the reason of the open field). History OFF: the tap only shows the bubble.
     * If the picker cannot open, a tap pauses for the length used last. Returns null on any problem.
     */
    private fun histPauseKey(): Button? = try {
        fun label(): String = com.mgb.keyboard.hist.HistPause.keyLabel(prefs.bool("hist_on", false), HistStore.isPaused(prefs))
        fun tipText(): String = com.mgb.keyboard.hist.HistPause.tip(prefs.bool("hist_on", false), prefs.bool("hist_pause", false), HistStore.pauseUntil(prefs), System.currentTimeMillis(), HistStore.lastReason())
        var kk: Button? = null
        fun bubble() {
            val b = kk ?: return
            b.text = label()
            ToolTip.show(b, prefs, tipText())
            b.postDelayed({ try { ToolTip.dismiss() } catch (_: Throwable) { } }, 2200L)
        }
        val k = key(label(), 1f) {
            try {
                val b = kk
                if (histPick != null) { try { histPick?.dismiss() } catch (_: Throwable) { }; histPick = null; return@key }
                if (!prefs.bool("hist_on", false)) { bubble(); return@key }
                if (HistStore.isPaused(prefs)) { HistStore.pauseTap(this, prefs); bubble(); return@key }   // paused -> resume
                if (b == null || !histShowPicker(b) { bubble() }) { HistStore.pauseTap(this, prefs); bubble() }   // no picker possible: last length
            } catch (_: Throwable) { }
        }
        kk = k
        k.textSize = try { BarSize.textSp(prefs.int("tb_ipct", BarSize.DEF)) } catch (_: Throwable) { 12f }
        attachEdit(k, Toolbar.title("hpause"))
        k
    } catch (_: Throwable) { null }

    /** v0.2.7: hold a toolbar key 1.5 s -> "Edit shortcut" bubble -> quick add / remove page. */
    private fun attachEdit(b: Button, tip: String? = null) { try { ToolbarEdit.attach(b, prefs, tip) { showPanel("tbquick") } } catch (_: Throwable) { } }

    private fun modeKey(heightDp: Int?): Button {
        val on = pcState.isPc()
        val k = key(if (on) "PC" else "PH", 1f) { toggleMode() }
        JabraIcons.putThemed(this, k, if (on) "mode_pc" else "mode_phone")
        if (heightDp != null) { (k.layoutParams as LinearLayout.LayoutParams).height = dp(heightDp); k.textSize = 12f }
        return k
    }

    private fun showLetters(fade: Boolean = false) {   // v0.48.0: fade = soft fade-in of the letters (pad -> letters after a deselect)
        cancelAutoPad()   // v0.48.0: letters on screen again = no pending auto-open of the pad
        if (!ReplaceMainKb.active()) { try { ReplaceFloatWin.dismissLive() } catch (_: Throwable) { } }   // v0.39.3 (FLOAT F4): the floating Replace window never stays on the letters (v0.68.0: except while the main keyboard types into Find / With)
        try { FormatFloatWin.dismissLive() } catch (_: Throwable) { }   // v0.45.7: the floating Formatter window never stays on the letters
        try { UiKit.closeSelect() } catch (_: Throwable) { }   // v0.19.6 (S7): panel switch closes an open dropdown list
        val c = container ?: return
        autoNumpad = false
        inPanel = false   // v0.3.3
        autoPadOpen = false   // v0.47.1: letters are back on screen (for any reason) -- any auto-open session is over
        c.removeAllViews()
        try {
            letterKeys.clear(); numKeys.clear()
            val kb0 = buildKeyboard()
            val strip0 = if (ReplaceMainKb.active()) { try { ReplaceFloatWin.requestCursor(currentInputConnection) } catch (_: Throwable) { }; try { rpPanel.mainKbStrip() } catch (_: Throwable) { null } } else null   // v0.68.0 (MAINKB): Find / With strip above the letters
            if (strip0 != null) { val w0 = LinearLayout(this); w0.orientation = LinearLayout.VERTICAL; w0.addView(strip0); w0.addView(kb0); c.addView(w0) } else c.addView(kb0)
        } catch (_: Throwable) {
            c.addView(LinearLayout(this))
        }
        try { KeyPopup.attachHost(c) } catch (_: Throwable) { }   // v0.9.9 (V4): removeAllViews() removed the overlay, put it back on top
        if (fade) { try { c.getChildAt(0)?.let { AppMotion.fadeIn(it, 110, false) } } catch (_: Throwable) { } }   // v0.48.0: same 0.1 s fade as a panel opening (no motion when the phone's animations are off)
    }

    // v0.17.53 (M1): the tools row (toolbar, or the suggestion row) stays on top of the number / symbol page, so letters -> numbers keeps the same top row (English, Bangla, Bangla fixed).
    // Pref tools_keep (default ON). Not for the number pad that opens by itself in number / phone fields. Any problem = the page as before (no row).
    private fun keepsTools(name: String): Boolean = (name == "symbols" || name == "numpad") && !autoNumpad && prefs.bool("tools_keep", true)

    private fun withTools(name: String, v: View): View {
        if (!keepsTools(name)) return v
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        try {   // same decision as buildKeyboard0: toolbar OR suggestion row
            if (prefs.bool("edit_bar", true) && !sg.wants(sgTools)) {
                val tb = try { if (prefs.bool("tb_custom", true)) Toolbar.build(this, prefs, tbHost) else null } catch (_: Throwable) { null }
                if (tb != null) wrap.addView(tb)
            }
        } catch (_: Throwable) { }
        try { sg.attach(wrap, sgTools) } catch (_: Throwable) { }
        if (wrap.childCount == 0) return v
        val edgePx = try { dp(com.mgb.keyboard.typing.EdgePlan.edgeDp(prefs.int("edge_dp", -1))) } catch (_: Throwable) { dp(2) }
        wrap.setBackgroundColor(Color.parseColor("#DDDDDD"))
        try { JabraThemes.paint(prefs, wrap) } catch (_: Throwable) { }
        wrap.setPadding(edgePx, dp(4), edgePx, dp(4))   // same frame as the letters keyboard
        try { v.background = null; v.setPadding(0, 0, 0, 0) } catch (_: Throwable) { }   // the page sits inside the frame above
        wrap.addView(v)
        return wrap
    }

    /** v0.17.53 (M1): rebuild after the top row changed (suggestions <-> toolbar, fold): the number / symbol page stays, anything else = the letters. */
    private fun reshowTop() {
        try { if (inPanel && keepsTools(shownPanel)) { showPanel(shownPanel); return } } catch (_: Throwable) { }
        showLetters()
    }

    /** v0.28.0 (R3): same as the toolbar key "rp": never in password fields, reset the old Find / With, then the panel. */
    /** v0.29.0: Find & Replace on ONE clip (clip More tray > Replace). Result is saved back into the same clip. */
    private fun openReplaceInClip(item: com.mgb.keyboard.clip.ClipList.Item) {
        try { rpPanel.openForClip(ClipReplaceIo(clipStore, item.text, ImeFmtIo(this) { pwdField })) } catch (_: Throwable) { return }
        showPanel("replace")
    }

    private fun openReplaceFresh() {
        try { if (pwdField) { showLetters(); return } } catch (_: Throwable) { }
        try { rpPanel.reset() } catch (_: Throwable) { }
        showPanel("replace")
    }

    private fun showPanel(name: String, forceFade: Boolean = false) {   // v0.48.0: forceFade = fade even though inPanel / shownPanel were pre-set (auto-open of the pad)
        if (name != "replace" && name != "symbols" && name != "numpad") { try { ReplaceMainKb.abort() } catch (_: Throwable) { } }   // v0.68.0 (MAINKB): another panel = the main keyboard stops typing into Find / With (123 / symbols pages keep it)
        if (name == "replace") { try { ReplaceFloatWin.requestCursor(currentInputConnection) } catch (_: Throwable) { } }   // v0.75.0 (P7): where is the text field? (the floating window keeps clear of it)
        if (name != "replace" && !(ReplaceMainKb.active() && (name == "symbols" || name == "numpad"))) { try { ReplaceFloatWin.dismissLive() } catch (_: Throwable) { } }   // v0.39.3 (FLOAT F4)
        if (name != "format") { try { FormatFloatWin.dismissLive() } catch (_: Throwable) { } }   // v0.45.7
        try { UiKit.closeSelect() } catch (_: Throwable) { }   // v0.19.6 (S7)
        val c = container ?: return
        commitWord()
        if (PanelGuard.blocked(this, name)) { BackupStore.toast(this, "Panel switched off after 2 crashes. See Health Check in the app screen."); showLetters(); return }   // v0.5.3
        val v0 = try { if (name == "clipboard") { try { clipPanel.fitPx = if (!inPanel && c.height > 0) c.height else lettersH } catch (_: Throwable) { }; clipPanel.build() } else if (name == "format") fmtPanel.build() else if (name == "more") morePanel.build() else if (name == "emoji") emojiPanel.build() else if (name == "gif") gifPanel.build() else if (name == "typing") typingPanel.build() else if (name == "size") sizePanel.build() else if (name == "toolbar") toolbarPanel.build() else if (name == "tbquick") toolbarQuick.build() else if (name == "pad") padPanel.build(inPanel && shownPanel == "pad") else if (name == "themes") themePanel.build() else if (name == "vault") vaultPanel.build() else if (name == "tt") ttPanel.build() else if (name == "replace") rpPanel.build() else if (name == "profiles") profilePanel.build() else if (name == "keymap") { try { keyMapPanel.fitPx = if (!inPanel && c.height > 0) c.height else lettersH } catch (_: Throwable) { }; keyMapPanel.build() } else if (name == "tstudio") studioPanel.build() else if (name == "pcmore" || name == "pcnum") pcMorePanel.build(name) else panels.build(name) } catch (_: Throwable) { try { PanelGuard.failed(this, name) } catch (_: Throwable) { }; null }   // v0.0.8: "format"; v0.1.0: "emoji"; v0.1.1: "typing"
        val v = if (v0 == null) null else try { withTools(name, v0) } catch (_: Throwable) { v0 }   // v0.17.53 (M1): tools row stays on the number / symbol page
        if (v == null) { showLetters(); return }
        try { PanelGuard.ok(this, name) } catch (_: Throwable) { }   // v0.5.3
        try { JabraOneHand.apply(this, prefs, v) } catch (_: Throwable) { }   // v0.1.0
        try { if (!inPanel && c.height > 0) lettersH = c.height } catch (_: Throwable) { }   // v0.3.3: remember the letters-keyboard height
        val freshPanel = forceFade || !inPanel || name != shownPanel   // v0.18: true only when a panel REALLY opens (not when the same panel is rebuilt after a tap)
        shownPanel = name
        inPanel = true
        val shown0 = try { capTall(name, v, c) } catch (_: Throwable) { v }   // v0.3.3: tall panel = scrolls, window never grows
        try { stretchToLetters(name, v, shown0) } catch (_: Throwable) { }   // v0.45.5: Formatter / Replace = as tall as the letters keyboard
        val shown = try { fitWide(shown0, c) } catch (_: Throwable) { shown0 }   // v0.10.21 (D4): window wider than 700dp = centred 600dp column
        c.removeAllViews()
        c.addView(shown)
        if (freshPanel) { try { AppMotion.fadeIn(shown, 110, false) } catch (_: Throwable) { } }   // v0.18: soft 0.1 s fade when a panel opens (no motion when the phone's animations are off)
    }

    // v0.3.3 FIX: a tall panel (More settings has ~13 rows) made the keyboard window taller than the screen part the app
    // leaves free -> the app / browser text bar jumped up and the bottom rows were cut off. Now such a panel is capped to
    // the letters-keyboard height and scrolls inside. Panels that already fit are NOT wrapped (no change).
    private var inPanel = false
    private var autoPadOpen = false   // v0.47.1: true only while the cursor pad is open BECAUSE autoOpenPadForSelection() opened it (never set for a manual open) -- lets a deselect close it again without touching a pad the user opened themselves
    private var shownPanel = ""   // v0.18: name of the panel on screen (for the open fade)
    private var lettersH = 0
    /** v0.10.21 (D4): tablet / fold / split screen wider than 700dp: panel content in a centred 600dp column (letters keyboard untouched). Phones: returns v itself. */
    private fun fitWide(v: View, c: FrameLayout): View {
        val wDp = if (c.width > 0) (c.width / resources.displayMetrics.density).toInt() else resources.configuration.screenWidthDp
        if (!com.mgb.keyboard.typing.FitPlan.shouldWrap(wDp)) return v
        val h = v.layoutParams?.height ?: FrameLayout.LayoutParams.WRAP_CONTENT
        val box = FrameLayout(this)
        box.layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, h)
        val lp = FrameLayout.LayoutParams(dp(com.mgb.keyboard.typing.FitPlan.maxContentWidthDp(wDp)), h)
        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL
        v.layoutParams = lp
        box.addView(v)
        return box
    }

    /**
     * v0.45.5: the Formatter and Replace panels were only as tall as their content = shorter than the letters keyboard. Now they are exactly as
     * tall as the letters keyboard (lettersH): a panel that is too tall already scrolls inside (capTall); a panel that is too short gets a minimum
     * height and its list / scroll area (the last ScrollView of the panel) takes the extra room, so the button rows stay at the bottom.
     * Any problem = the panel keeps its old height. Other panels are not touched.
     */
    private fun stretchToLetters(name: String, v: View, shown: View) {
        if (name != "format" && name != "replace") return
        if (shown !== v) return   // capped: the scroll wrapper already has the letters height
        if (lettersH <= 0) return
        val ll = v as? LinearLayout ?: return
        val last = (0 until ll.childCount).map { ll.getChildAt(it) }.lastOrNull { it is ScrollView }
        val lp = last?.layoutParams as? LinearLayout.LayoutParams
        if (last != null && lp != null) { lp.weight = 1f; last.layoutParams = lp }
        ll.minimumHeight = lettersH
    }

    private fun capTall(name: String, v: View, c: FrameLayout): View {
        if (name != "settings" && name != "more" && name != "typing" && name != "size" && name != "themes" && name != "vault" && name != "tt" && name != "replace" && name != "profiles" && name != "tstudio" && name != "keymap" && name != "pad" && name != "format") return v   // v0.45.3: the pad got a 5th row: too tall = scrolls inside, the window never grows
        val cap = if (lettersH > 0) maxOf(lettersH, dp(keyDp() * 4 + 16)) else dp(38 + 5 * (keyDp() + 4))
        val w = if (c.width > 0) c.width else resources.displayMetrics.widthPixels
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        if (v.measuredHeight <= cap) return v
        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, cap)
        sv.addView(v)
        return sv
    }

    /** Space-drag: move the cursor n steps (negative = left). Stage 1 = DPAD key events; if the app ignores them nothing happens. */
    private fun moveCursor(n: Int) {
        commitWord()
        InputSafe.moveCursor(currentInputConnection, n)   // v0.3.1: same DPAD events; setSelection fallback if the app refuses them
    }

    private fun onLetter(c: Char) {
        try { if (pcState.isPc() && pcState.meta() != 0 && c in 'a'..'z') { pcSend(KeyEvent.KEYCODE_A + (c - 'a'), 0); return } } catch (_: Throwable) { }   // v0.1.2: Ctrl / Alt + letter in PC mode
        val ch = if (shift) c.uppercaseChar() else c
        if (shift) { shiftSt.typed(); refreshLetters() }   // v0.0.9: caps lock stays, one-shot shift ends
        if (probhatOn() && probhatType(ch)) return   // v0.0.4: fixed Bangla layout (not in password/email/URL/number fields)
        if (!phoneticOn()) { typeText(ch.toString()); return }
        buf.append(ch)
        renderWord()
    }

    private fun toBangla(roman: String): String {
        try {   // v0.16.3 (X3): pref bn_map 1 (default) = Ridmik key map; any problem falls back to the Classic Avro rules below
            if (prefs.int("bn_map", 1) != 0) return com.mgb.keyboard.phonetic.RidmikMap.convert(roman)
        } catch (_: Throwable) { }
        return try { AvroPhonetic.convert(roman) } catch (_: Throwable) { roman } // fallback: show Latin letters
    }

    private fun renderWord() {
        if (ReplaceMainKb.active()) { ReplaceMainKb.compose(toBangla(buf.toString())); return }   // v0.68.0 (MAINKB)
        val ic = currentInputConnection ?: return
        ic.setComposingText(toBangla(buf.toString()), 1)
        try { sg.schedule() } catch (_: Throwable) { }   // v0.10.1 (G2)
    }

    /** Finish the word being typed (called before space, punctuation, enter, language switch). */
    private fun commitWord() {
        if (buf.isEmpty()) return
        val ic = currentInputConnection
        val word = toBangla(buf.toString())
        buf.setLength(0)
        if (ReplaceMainKb.active()) { ReplaceMainKb.compose(""); ReplaceMainKb.type(word); return }   // v0.68.0 (MAINKB)
        ic?.commitText(word, 1)
        try { histType(word) } catch (_: Throwable) { }   // v0.20.0 (H1)
    }

    /** v0.3.2: long hold on Backspace = delete one whole word per tick (setting bs_word). Avro word being typed = cleared at once. */
    /** v0.68.0 (MAINKB): Backspace while the main keyboard types into Replace > Find / With (the Avro word in progress first). */
    private fun rpKbBack(): Boolean {
        if (!ReplaceMainKb.active()) return false
        if (buf.isNotEmpty()) { buf.setLength(buf.length - 1); ReplaceMainKb.compose(if (buf.isEmpty()) "" else toBangla(buf.toString())) } else ReplaceMainKb.back()
        return true
    }

    private fun rpKbBackWord(): Boolean {
        if (!ReplaceMainKb.active()) return false
        if (buf.isNotEmpty()) { buf.setLength(0); ReplaceMainKb.compose("") } else ReplaceMainKb.backWord()
        return true
    }

    private fun onBackspaceWord() {
        if (rpKbBackWord()) return   // v0.68.0 (MAINKB)
        if (buf.isNotEmpty()) { buf.setLength(0); currentInputConnection?.setComposingText("", 1) }
        else { InputSafe.deleteWord(currentInputConnection); try { if (histOk()) HistStore.backWord() } catch (_: Throwable) { } }   // v0.20.0 (H1)
    }

    /**
     * v0.48.2: a selection is on screen = Backspace deletes THAT, always, on the first tap. Before this, the first tap could be used up by
     * "undo the last auto-correct" or by the half-typed word in buf, or the app could ignore the DEL key for a selection (long selection,
     * WebView...), so the pad's delete key "did nothing" and the next tap (keyboard delete) worked. Order: drop the composing word, replace the selection
     * with "" (commitText), and if the app still shows a selection fall back to the DEL key. false = no selection, the normal code runs.
     */
    private fun deleteSelectionNow(): Boolean {
        val ic = currentInputConnection ?: return false
        return try {
            val sel0 = ic.getSelectedText(0)
            val has = if (sel0 == null) selNowS != selNowE else sel0.isNotEmpty()   // null = this app can not tell: trust the last reported selection
            if (!has) return false
            if (buf.isNotEmpty()) { buf.setLength(0) }
            ic.beginBatchEdit()
            try { ic.finishComposingText(); ic.commitText("", 1) } finally { ic.endBatchEdit() }
            val left = try { ic.getSelectedText(0) } catch (_: Throwable) { null }
            if (!left.isNullOrEmpty()) InputSafe.backspace(ic)   // the app kept the selection: the DEL key as the second try
            true
        } catch (_: Throwable) { false }
    }

    private fun onBackspace() {
        if (rpKbBack()) return   // v0.68.0 (MAINKB)
        pendingKind = com.mgb.keyboard.typing.AutoCapGate.E_BACKSPACE   // v0.6.1
        if (selNowS != selNowE && deleteSelectionNow()) return   // v0.48.2: selection first (see deleteSelectionNow)
        if (buf.isEmpty() && (try { sg.undoAutoCorrect() } catch (_: Throwable) { false })) return   // v0.10.3 (G3.2): backspace right after an auto-correct = undo
        if (buf.isNotEmpty()) {
            buf.setLength(buf.length - 1)
            if (buf.isEmpty()) currentInputConnection?.setComposingText("", 1) else renderWord()
        } else {
            InputSafe.backspace(currentInputConnection)   // v0.3.1: same DEL event; delete-text fallback if the app refuses it
            try { histBack(1) } catch (_: Throwable) { }   // v0.20.0 (H1)
        }
    }

    /** v0.17.62 (R2): true = English switched off or a manual language order: the new rules in typing/LangModes.java. Default (English on, order 0) = false = the old code runs exactly as before. */
    private fun langCustom(): Boolean = try { com.mgb.keyboard.typing.LangModes.custom(prefs.bool("lang_en_on", true), prefs.int("lang_order", 0)) } catch (_: Throwable) { false }
    private fun lmEn(): Boolean = prefs.bool("lang_en_on", true)
    private fun lmOrder(): Int = prefs.int("lang_order", 0)

    /** v0.17.62 (R2): a switched-off mode (e.g. English off) must not stay active after the setting changed: move to the first mode that is on. State only, no rebuild here. */
    private fun fixLangState() {
        if (!langCustom()) return
        val t = com.mgb.keyboard.typing.LangModes.normalize(bangla, probhat, lmOrder(), lmEn(), prefs.bool("lang_avro_on", true), prefs.bool("lang_probhat_on", true))
        if ((t[0] == 1) != bangla || (t[1] == 1) != probhat) { bangla = t[0] == 1; probhat = t[1] == 1; persistLang() }
    }

    /** v0.5.0: apply a LangOrder result {bangla, probhat}: same state + prefs writes as the old code. v0.9.8: persist = false while a space swipe is going on (saved once at finger up). */
    private fun applyLang(t: IntArray, persist: Boolean = true) {
        bangla = t[0] == 1
        probhat = t[1] == 1
        if (persist) persistLang()
        afterLangChange()
    }

    /** v0.9.8 (V3): the two prefs writes of applyLang, now callable once (swipe end). */
    private fun persistLang() {
        prefs.setStr("bn_layout", if (probhat) "probhat" else "avro")
        try { getSharedPreferences("jabra", MODE_PRIVATE).edit().putBoolean("bangla", bangla).apply() } catch (_: Throwable) { }
    }

    private val langSess = com.mgb.keyboard.typing.LangSwipe.Session()   // v0.9.8

    /** v0.8.9: space hold + swipe: [n] steps (+ = next language among those switched on). v0.9.8: state only in memory + soft tick; prefs are written at finger up (endLangSwipe). */
    private fun swipeLang(n: Int) {
        commitWord()
        try {
            val a = prefs.bool("lang_avro_on", true)
            val p = prefs.bool("lang_probhat_on", true)
            val nt = if (langCustom()) com.mgb.keyboard.typing.LangModes.step(bangla, probhat, lmOrder(), lmEn(), a, p, n) else com.mgb.keyboard.typing.LangSwipe.step(bangla, probhat, a, p, n)   // v0.17.62 (R2)
            langSess.begin(bangla, probhat)
            applyLang(nt, false)
            langSess.move(bangla, probhat)
            try {
                if (com.mgb.keyboard.typing.LangSwipe.tickOn(prefs.bool("space_lang", false), prefs.bool("sp_tick", true)))
                    spaceBtn?.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            } catch (_: Throwable) { }
        } catch (_: Throwable) {
            try { applyLang(com.mgb.keyboard.typing.LangSwipe.step(bangla, probhat, prefs.bool("lang_avro_on", true), prefs.bool("lang_probhat_on", true), n)) } catch (_: Throwable) { }   // v0.8.9 behaviour
        }
    }

    /** v0.9.8 (V3): finger up = save the language ONCE (only if it changed); cancel = back to the language the swipe started on (nothing was saved). */
    private fun endLangSwipe(cancelled: Boolean) {
        try {
            if (cancelled) { val s = langSess.cancel(); if (s != null) applyLang(s, false) }
            else { val s = langSess.finish(); if (s != null) persistLang() }
        } catch (_: Throwable) { }
    }

    /** v0.9.2 (R3): bubble above the space key with the ACTIVE language while swiping (setting sp_preview, default ON; only with space_lang ON). */
    private fun langBubble(v: View) {
        try {
            if (com.mgb.keyboard.typing.LangSwipe.previewOn(prefs.bool("space_lang", false), prefs.bool("sp_preview", true)))
                KeyPopup.showText(v, com.mgb.keyboard.typing.LangSwipe.label(bangla, probhat), prefs)
        } catch (_: Throwable) { }
    }

    private fun toggleLang() {
        commitWord()
        try { if (langCustom()) { applyLang(com.mgb.keyboard.typing.LangModes.tap(bangla, probhat, lmOrder(), lmEn(), prefs.bool("lang_avro_on", true), prefs.bool("lang_probhat_on", true), prefs.int("lang_tap", 0), prefs.int("lang_fav", 0))); return } } catch (_: Throwable) { }   // v0.17.62 (R2)
        try { applyLang(com.mgb.keyboard.typing.LangOrder.tap(bangla, probhat, prefs.bool("lang_avro_on", true), prefs.bool("lang_probhat_on", true), prefs.int("lang_tap", 0), prefs.int("lang_fav", 0))); return } catch (_: Throwable) { }   // v0.5.0 (defaults = old behaviour); any problem = old code below
        bangla = !bangla
        try { getSharedPreferences("jabra", MODE_PRIVATE).edit().putBoolean("bangla", bangla).apply() } catch (_: Throwable) { }
        afterLangChange()   // v0.0.4: sets lang/danda captions and letter labels (was 2 lines here)
    }

    private fun buildKeyboard(): View {   // v0.9.10 (V5): timing wrapper, body unchanged below
        val ps = KeyCfg.pStart()
        try { return buildKeyboard0() } finally { KeyCfg.pEnd(com.mgb.keyboard.typing.KeyTiming.BUILD, ps) }
    }

    private fun buildKeyboard0(): View {
        try { KeyPopup.invalidate() } catch (_: Throwable) { }   // v0.9.0: key bubble is rebuilt on the next press (theme / look may have changed)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor("#DDDDDD"))
        val edgePx = try { dp(com.mgb.keyboard.typing.EdgePlan.edgeDp(prefs.int("edge_dp", -1))) } catch (_: Throwable) { dp(2) }   // v0.10.26: edge distance (unset = 2 dp = old)
        root.setPadding(edgePx, dp(4), edgePx, dp(4))
        try { JabraThemes.paint(prefs, root) } catch (_: Throwable) { }   // v0.1.0: theme background (Classic = same grey)   // v0.2.6

        try { pcState.setPc(prefs.bool("pc_mode", false)) } catch (_: Throwable) { }   // v0.1.2: pref pc_mode is the one truth
        // v0.0.6: edit bar (setting "edit_bar", default ON): clipboard / select all / cut / copy / paste / paste plain
        try {
            if (prefs.bool("edit_bar", true) && !sg.wants(sgTools)) {   // v0.10.1 (G2): the suggestion row takes the toolbar's place
                val tb = try { if (prefs.bool("tb_custom", true)) Toolbar.build(this, prefs, tbHost) else null } catch (_: Throwable) { null }   // v0.2.1
                if (tb != null) root.addView(tb) else {   // v0.2.1: custom toolbar, else the old bar below
                val eb = row()
                try { if (prefs.bool("mode_key", true)) eb.addView(modeKey(barH())) } catch (_: Throwable) { }   // v0.1.2: first key of the edit bar
                val items0 = arrayOf("Clip" to "clip",   // v0.17.72 (S5): icons OFF = word, not emoji
                     "All" to "all", "Cut" to "cut", "Copy" to "copy", "Paste" to "paste", "Plain" to "plain")
                val items = if (prefs.bool("fmt_on", true)) items0 + ("Aa" to "fmt") else items0   // v0.0.8: formatter button (setting "fmt_on")
                for ((label, kind) in items) {
                    val k = key(label, 1f) { if (kind == "clip") openClipboard() else if (kind == "fmt") openFormatter() else editAction(kind) }
                    JabraIcons.putThemed(this, k, kind)   // v0.0.7: own icon (kind = clip/all/cut/copy/paste/plain); Icons OFF = old text
                    (k.layoutParams as LinearLayout.LayoutParams).height = dp(barH())   // v0.16.6 (X6)
                    k.textSize = try { BarSize.textSp(prefs.int("tb_ipct", BarSize.DEF)) } catch (_: Throwable) { 12f }
                    eb.addView(k)
                }
                root.addView(eb)
                }   // v0.2.1
            }
        } catch (_: Throwable) { }

        try { sg.attach(root, sgTools) } catch (_: Throwable) { }   // v0.10.1 (G2): suggestion row at the top of the keyboard (pref sg_on; replaces the toolbar; its left icon opens the toolbar)
        // v0.1.2: PC rows (only in PC mode)
        pcLayerMods.clear(); pcRows = null
        try {
            if (pcState.isPc()) {
                // v0.17.50 (PC2): PC rows as a layout layer (custom keyboard ON + pref pc_layer, default ON); any problem = the old PcRows (fallback, unchanged)
                var viaLayer = false
                val pcAdded = mutableListOf<View>()
                try {
                    if (prefs.bool("pc_layer", true) && com.mgb.keyboard.layout.LayoutGuard.customOn(prefs.int("kb_custom", 0))) {
                        val pcr = CustomRows(customHost, prefs, "pc")
                        val built = pcr.build(com.mgb.keyboard.layout.LayoutDefaults.pcModel(prefs.bool("pc_frow", true), if (prefs.bool("pc_chips", true)) com.mgb.keyboard.typing.PcChord.chips(prefs.str("pc_chips_list", "")) else null)) { row() }   // v0.17.51 (PC3): + row 4 (chips, More, Num)
                        if (built.isNotEmpty()) { built.forEach { root.addView(it); pcAdded.add(it) }; viaLayer = true }
                    }
                } catch (_: Throwable) { viaLayer = false; pcLayerMods.clear(); try { pcAdded.forEach { root.removeView(it) } } catch (_: Throwable) { } }
                if (!viaLayer) { val pr = PcRows(this, pcState, pcIo); pcRows = pr; val pv = pr.view(); if (pv != null) root.addView(pv) }
                pcRefresh()
            }
        } catch (_: Throwable) { }
        // v0.5.0: custom character row (pref xrow_chars, set in Typing options; default empty = no row)
        try {
            val cr = com.mgb.keyboard.typing.LangOrder.customRow(prefs.str("xrow_chars", ""))
            if (cr.isNotEmpty()) { val xr = row(); cr.forEach { c -> xr.addView(key(c, 1f) { commitWord(); typeText(c) }) }; root.addView(xr) }
        } catch (_: Throwable) { }
        classicNrRow = null   // v0.17.6 (K5a.2)
        // v0.0.5: number row (setting "numrow", default ON). If it fails the keyboard just has no number row.
        try {
            if (prefs.bool("numrow", true)) {
                val nr = row()
                val nrMode = try { com.mgb.keyboard.typing.NumRowPlan.sanitizeMode(prefs.int("nr_mode", 0)) } catch (_: Throwable) { 0 }   // v0.16.7 (X7): 0 = old code path
                if (nrMode == 0) "1234567890".forEach { d -> nr.addView(key(d.toString(), 1f) { commitWord(); typeText(numDigit(d)) }) }   // v0.9.4: numDigit = Latin unless numrow_bn
                else try {   // v0.16.7 (X7): mode 1 = digits + symbol on long-press, mode 2 = own characters; own keys, no HintKeys / numrow_bn
                    val nrChars = prefs.str("nr_chars", "")
                    val labs = com.mgb.keyboard.typing.NumRowPlan.labels(nrMode, nrChars)
                    val lps = com.mgb.keyboard.typing.NumRowPlan.longPress(nrMode, nrChars)
                    for (i in labs.indices) {
                        val lab = labs[i]; val sym = lps[i]
                        val nk = key(lab, 1f) { commitWord(); typeText(lab) }
                        if (sym.isNotEmpty()) {
                            nk.setOnLongClickListener { commitWord(); typeText(sym); try { feedback(nk) } catch (_: Throwable) { }; true }
                            try { nk.foreground = HintKeys.HintDrawable(sym, try { JabraThemes.iconColor(prefs) } catch (_: Throwable) { android.graphics.Color.parseColor("#222222") }) } catch (_: Throwable) { }
                        }
                        nr.addView(nk)
                    }
                } catch (_: Throwable) { if (nr.childCount == 0) "1234567890".forEach { d -> nr.addView(key(d.toString(), 1f) { commitWord(); typeText(d.toString()) }) } }
                if (nrMode == 0) try {   // v0.8.6: Bangla digit hint on the number row (setting hint_digits, default OFF = nothing attached, old behaviour)
                    if (prefs.bool("hint_digits", false) || prefs.bool("numrow_bn", false)) {   // v0.9.4: numrow_bn also needs the hint listener (Latin digit on long-press)
                        for (i in 0 until nr.childCount) { val nb = nr.getChildAt(i) as Button; nb.tag = "1234567890"[i]; numKeys.add(nb); HintKeys.attach(nb, prefs, hintHost); HintKeys.refresh(nb, prefs, hintHost) }
                        relabelNumbers()   // v0.9.4
                    } else {
                        for (i in 0 until nr.childCount) KeyCfg.attachDown(nr.getChildAt(i), prefs) { v -> feedback(v) }   // v0.9.1: number row without hints = tiny listener for fb_down
                    }
                } catch (_: Throwable) { }
                try { val lp = prefs.int("letter_pct", -1); if (com.mgb.keyboard.typing.SizePct.letterValid(lp)) for (i in 0 until nr.childCount) (nr.getChildAt(i) as Button).textSize = com.mgb.keyboard.typing.SizePct.letterSp(lp) } catch (_: Throwable) { }   // v0.3.4: number row follows Letter size %
                try { if (prefs.bool("letter_bold", false)) for (i in 0 until nr.childCount) { val nb = nr.getChildAt(i) as Button; nb.setTypeface(nb.typeface, android.graphics.Typeface.BOLD) } } catch (_: Throwable) { }   // v0.3.4: and Bold letters
                try { if (prefs.bool("numrow_large", false)) for (i in 0 until nr.childCount) { (nr.getChildAt(i).layoutParams as LinearLayout.LayoutParams).height = dp(keyDp() + 12); (nr.getChildAt(i) as Button).textSize = 18f * (try { val lq = prefs.int("letter_pct", -1); if (com.mgb.keyboard.typing.SizePct.letterValid(lq)) lq / 100f else 1f } catch (_: Throwable) { 1f }) } } catch (_: Throwable) { }   // v0.1.3: Large number row (setting numrow_large)
                try {   // v0.16.7 (X7): height % (100 = nothing changes)
                    val nrPct = com.mgb.keyboard.typing.NumRowPlan.sanitizePct(prefs.int("nr_hpct", 100))
                    if (nrPct != 100) { val hpx = dp(com.mgb.keyboard.typing.NumRowPlan.heightDp(keyDp(), prefs.bool("numrow_large", false), nrPct)); for (i in 0 until nr.childCount) (nr.getChildAt(i).layoutParams as LinearLayout.LayoutParams).height = hpx }
                } catch (_: Throwable) { }
                root.addView(nr)
                classicNrRow = nr   // v0.17.6 (K5a.2)
            }
        } catch (_: Throwable) { }
        // v0.0.4: Probhat extra row (vowels, ঁ ঃ ৎ). Hidden (GONE) unless Probhat is active.
        // v0.9.10.3: the Probhat vowel row (and its reserved blank space in English / Avro) is gone; Probhat fits in the 3 letter rows
        pbExtraKeys.clear()
        homeGaps.clear()   // v0.10.25

        val letterRowsAt = root.childCount   // v0.17.5 (K5a.1): where the custom rows go
        val r1 = row()
        "qwertyuiop".forEach { r1.addView(letter(it)) }
        try { ProbhatLayout.EXTRA_ROW1.forEach { pbExtra(r1, it) } } catch (_: Throwable) { }   // v0.9.10.3
        root.addView(r1)

        val r2 = row()
        val rowGapOn = try { prefs.bool("row_gap", true) } catch (_: Throwable) { false }   // v0.10.25: home row side gap (default ON; OFF = exactly v0.10.24)
        try { if (rowGapOn) r2.addView(homeGapView()) } catch (_: Throwable) { }   // v0.10.25: free space left of "a"
        "asdfghjkl".forEach { r2.addView(letter(it)) }
        try { ProbhatLayout.EXTRA_ROW2.forEach { pbExtra(r2, it) } } catch (_: Throwable) { }   // v0.9.10.3
        try { if (rowGapOn) r2.addView(homeGapView()) } catch (_: Throwable) { }   // v0.10.25: free space right of "l"
        root.addView(r2)

        val r3 = row()
        val shb = JabraIcons.putThemed(this, key("⇧", 1.5f) { if (!shiftCaseSel()) { shiftSt.tap(android.os.SystemClock.uptimeMillis()); refreshLetters() } }, "shift")   // v0.0.7 + v0.0.9 (double tap = caps lock)
        shiftBtn = shb
        fn(shb)   // v0.1.5
        r3.addView(shb)
        "zxcvbnm".forEach { r3.addView(letter(it)) }
        try { ProbhatLayout.EXTRA_ROW3.forEach { pbExtra(r3, it) } } catch (_: Throwable) { }   // v0.9.10.3
        val bkb = JabraIcons.putThemed(this, key("⌫", 1.5f) { onBackspace() }, "back")   // v0.0.7
        try { if (prefs.bool("bs_repeat", true)) RepeatKeyHelper({ onBackspace() }, { v -> feedback(v) }, if (prefs.bool("bs_word", true)) ({ onBackspaceWord() }) else null).attach(bkb) } catch (_: Throwable) { }   // v0.0.9: hold = repeat
        r3.addView(fn(bkb))   // v0.1.5
        try {   // v0.10.26: extra gap beside Shift / Backspace (pref fn_gap, unset = 0 = old). The 2 big keys get a little less weight so z..m keep the width of the row above.
            val fg = com.mgb.keyboard.typing.EdgePlan.fnGapDp(prefs.int("fn_gap", -1))
            if (fg > 0) {
                val sdp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
                val fw = com.mgb.keyboard.typing.EdgePlan.fnWeight(fg, sdp, com.mgb.keyboard.typing.EdgePlan.edgeDp(prefs.int("edge_dp", -1)))
                (shb.layoutParams as LinearLayout.LayoutParams).let { it.weight = fw; it.rightMargin += dp(fg) }
                (bkb.layoutParams as LinearLayout.LayoutParams).let { it.weight = fw; it.leftMargin += dp(fg) }
            }
        } catch (_: Throwable) { }
        root.addView(r3)

        // v0.17.5 (K5a.1) / v0.17.6 (K5a.2): custom rows (pref kb_custom = 1 + a valid layout): number row + letter rows of en / av / pb (the bottom row follows below r4).
        // Any problem = nothing changes (the classic rows stay). The English layer is the anchor: without it the classic keyboard runs.
        customLetters = emptyMap(); customNr = null; customBots = emptyMap(); botSpaceBtns = emptyMap(); botLangBtns = emptyMap(); customRefNr = emptySet(); customBotOf = emptyMap()
        classicLetterRows = emptyList(); customShiftBtns.clear(); customSpaceBtn = null; customLangBtn = null
        var cmModel: com.mgb.keyboard.layout.LayoutDef? = null
        val insertedViews = mutableListOf<View>()
        try {
            val rn = ruleName(); builtRule = rn   // v0.17.17 (K13): layout rule for this app / language / screen
            val cm = LayoutStore.activeModel(this, prefs, rn)
            if (cm != null) {
                val sets = LinkedHashMap<String, CustomRows>()
                var at = letterRowsAt
                var nrSet: CustomRows? = null
                val nrc = CustomRows(customHost, prefs, "nr", true)
                val nrBuilt = nrc.build(cm) { row() }
                if (nrBuilt.isNotEmpty()) { nrBuilt.forEach { root.addView(it, at++); insertedViews.add(it) }; nrSet = nrc }
                for (id in arrayOf("en", "av", "pb")) {
                    val cr = CustomRows(customHost, prefs, id)
                    val built = cr.build(cm) { row() }
                    if (built.isNotEmpty()) { built.forEach { root.addView(it, at++); insertedViews.add(it) }; sets[id] = cr }
                }
                if (sets.containsKey("en")) {
                    val refN = HashSet<String>(); val refB = HashMap<String, String>()
                    for (id in sets.keys) cm.layer(id)?.rows?.forEach { if (it.share == "nr") refN.add(id); if (com.mgb.keyboard.layout.LayoutText.isBottomId(it.share)) refB[id] = it.share }   // v0.17.19 (L3)
                    customRefNr = refN; customBotOf = refB
                    customNr = nrSet
                    classicLetterRows = listOf(r1, r2, r3)
                    customLetters = sets
                    cmModel = cm
                    LayoutStore.disarmLater(this)
                } else {
                    insertedViews.forEach { root.removeView(it) }
                    customShiftBtns.clear()
                }
            }
        } catch (_: Throwable) {
            try { insertedViews.forEach { root.removeView(it) } } catch (_: Throwable) { }
            customLetters = emptyMap(); customNr = null; customRefNr = emptySet(); customBotOf = emptyMap(); classicLetterRows = emptyList(); customShiftBtns.clear(); cmModel = null
        }

        val r4 = row()
        val bst = try { com.mgb.keyboard.typing.BottomPlan.style(prefs.int("bot_style", 0)) } catch (_: Throwable) { 0 }   // v0.10.27: bottom row style (0 = old)
        val symKey = key("?123", com.mgb.keyboard.typing.BottomPlan.symWeight(bst)) { showPanel("symbols") }   // v0.0.5: symbols / number pad / settings panel
        try { JabraLongPress.attach(symKey, prefs) { pickKeyboard() } } catch (_: Throwable) { }
        KeyDots.attach(symKey, prefs)   // v0.10.27: "..." mark (pref key_dots, default OFF)   // v0.0.9: long-press = keyboard picker
        r4.addView(fn(symKey))   // v0.1.5
        val lb = key(langLabel(), com.mgb.keyboard.typing.BottomPlan.langWeight(bst)) { toggleLang() }
        try { JabraLongPress.attach(lb, prefs) { switchBnLayout() } } catch (_: Throwable) { }
        KeyDots.attach(lb, prefs)   // v0.10.27   // v0.0.4: long-press = Avro <-> Probhat
        val showLang = try { com.mgb.keyboard.typing.LangSwipe.langKeyVisible(prefs.bool("key_lang", true), prefs.bool("space_lang", false)) } catch (_: Throwable) { true }   // v0.8.9: EN key optional (only with space swipe ON)
        langBtn = if (showLang) lb else null
        if (showLang) r4.addView(fn(lb))   // v0.1.5
        try { if (prefs.bool("mode_key", true) && !prefs.bool("edit_bar", true)) r4.addView(modeKey(null)) } catch (_: Throwable) { }   // v0.1.2: edit bar OFF -> mode key here
        // v0.1.1: optional Globe / Voice / Emoji keys (settings key_globe / key_voice / key_emoji, all default OFF = same row as before)
        try {
            if (prefs.bool("key_globe", false)) r4.addView(JabraIcons.putThemed(this, key("\uD83C\uDF10", 1f) { commitWord(); switcher.globe() }, "globe"))
            if (prefs.bool("key_voice", false)) r4.addView(JabraIcons.putThemed(this, key("\uD83C\uDFA4", 1f) { commitWord(); switcher.voice() }, "mic"))
            if (prefs.bool("key_emoji", false)) r4.addView(JabraIcons.putThemed(this, key("\u263A", 1f) { emojiPanel.reset(); showPanel("emoji") }, "emoji"))
        } catch (_: Throwable) { }
        val commaKey = key(",", 1f) { commitWord(); typeText(",") }
        try { JabraLongPress.attach(commaKey, prefs) { emojiPanel.reset(); showPanel("emoji") } } catch (_: Throwable) { }
        KeyDots.attach(commaKey, prefs)   // v0.10.27   // v0.1.0: long-press "," = emoji panel
        r4.addView(commaKey)
        val spaceAction = { commitWord(); spaceKey() }   // v0.1.1: double space
        val qmShown = try { prefs.bool("key_qm", false) } catch (_: Throwable) { false }   // v0.17.1 (K1): the "?" / "।" key is HIDDEN by default (setting "Show ? / । key")
        val slideOn = try { com.mgb.keyboard.typing.SpacePlan.animOn(prefs.bool("space_lang", false), prefs.bool("sp_anim", true), AppMotion.scale(this)) } catch (_: Throwable) { false }   // v0.17.2 (K2): label slides with the finger (needs Space swipe ON, sp_anim ON, system animations ON)
        val sb = key("space", com.mgb.keyboard.typing.BottomPlan.spaceOld(qmShown), mk = { if (slideOn) SlideButton(this) else Button(this) }) { spaceAction() }   // v0.17.1: old style, key hidden = space takes the freed width
        try { JabraLook.shape(prefs, sb, JabraLook.PILL) } catch (_: Throwable) { }   // v0.1.5: pill space key
        val spaceLangOn = try { prefs.bool("space_lang", false) } catch (_: Throwable) { false }   // v0.8.9
        spaceBtn = if (spaceLangOn) sb else null
        if (spaceLangOn) { try { sb.text = com.mgb.keyboard.typing.LangSwipe.spaceLabel(bangla, probhat); sb.contentDescription = com.mgb.keyboard.typing.KeyDesc.spaceDesc(sb.text.toString()) } catch (_: Throwable) { } }   // v0.10.20: "Space, English"
        // v0.0.5: drag on space = move cursor. If attaching fails, the normal click above still types a space.
        try {   // v0.1.1: cursor speed (setting cursor_speed); v0.8.9: space_lang ON = swipe at once = language (v0.9.3: no hold)
            val sdh = SpaceDragHelper(resources.displayMetrics.density, { n -> moveCursor(n) }, { spaceAction() }, { v -> feedback(v) }, com.mgb.keyboard.typing.TypingLevels.stepDp(prefs.int("cursor_speed", com.mgb.keyboard.typing.TypingLevels.CS_DEFAULT)))
            if (spaceLangOn) sdh.attachLang(sb, { n -> swipeLang(n) }, { v -> try { v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) } catch (_: Throwable) { } },
                { v -> langBubble(v) }, { try { KeyPopup.hide() } catch (_: Throwable) { } },
                { c -> endLangSwipe(c) }, { try { com.mgb.keyboard.typing.LangSwipe.stepDp(prefs.int("sp_step", com.mgb.keyboard.typing.LangSwipe.STEP_DEFAULT)) } catch (_: Throwable) { com.mgb.keyboard.typing.LangSwipe.STEP_DP } },
                onSlide = { p, fin -> try { (sb as? SlideButton)?.let { if (fin) it.release(true) else it.follow(com.mgb.keyboard.typing.SpacePlan.slidePx(p, it.width.toFloat(), resources.displayMetrics.density)) } } catch (_: Throwable) { } }) else sdh.attach(sb)   // v0.17.2 (K2): label slide   // v0.9.8: save once at finger up, sp_step   // v0.9.2 (R3): live language bubble
        } catch (_: Throwable) { }
        r4.addView(sb)
        if (qmShown) {   // v0.17.1 (K1): shown only when the setting is ON (same key as before)
            val db = key(if (bangla) "।" else "?", 1f) { commitWord(); val d = dandaBtn?.text?.toString() ?: "."; typeText(if (latinOnly && d == "।") "?" else d) }
            dandaBtn = db
            r4.addView(db)
        } else dandaBtn = null   // forget the key of an earlier build (applyLang uses dandaBtn?.)
        val periodKey = key(com.mgb.keyboard.layout.LayoutRoute.dotLabel(dandaDot(), bangla && !latinOnly), 1f) { commitWord(); typeText(com.mgb.keyboard.layout.LayoutRoute.dotTap(dandaDot(), bangla && !latinOnly)) }   // v0.17.18 (L1): danda-dot rule (default ON); OFF = exactly the old key
        periodBtn = periodKey
        if (!qmShown) { try { JabraLongPress.attach(periodKey, prefs) { commitWord(); typeText(com.mgb.keyboard.layout.LayoutRoute.dotLong(dandaDot(), bangla && !latinOnly)) } } catch (_: Throwable) { } }   // v0.17.1 (K1); v0.17.18 (L1): rule ON + Bangla = long-press gives the full stop: long-press "." = "?" (Bangla: "।"; password / email / URL fields: always "?", same rule as the old key)
        r4.addView(periodKey)
        r4.addView(fn(enterIcon(key("⏎", com.mgb.keyboard.typing.BottomPlan.enterWeight(bst)) { commitWord(); doEnter() })))   // v0.17.70 (S4)   // v0.0.7 + v0.0.9
        try {   // v0.10.27: Ridmik-like bottom row: space takes what is left, so the row stays as wide as before (old style = space 4, nothing changes)
            if (com.mgb.keyboard.typing.BottomPlan.ridmik(bst)) {
                var others = 0f
                for (i in 0 until r4.childCount) { val c = r4.getChildAt(i); if (c !== sb) others += (c.layoutParams as LinearLayout.LayoutParams).weight }
                (sb.layoutParams as LinearLayout.LayoutParams).weight = com.mgb.keyboard.typing.BottomPlan.spaceWeight(bst, others, qmShown)
            }
        } catch (_: Throwable) { }
        try {   // v0.17.2 (K2): space bar width % (pref sp_wpct, 100 = nothing changes). Applied AFTER the Ridmik-style weight above, capped so the narrowest other key stays >= 24 dp.
            val wp = prefs.int("sp_wpct", com.mgb.keyboard.typing.SpacePlan.W_DEF)
            if (com.mgb.keyboard.typing.SpacePlan.sanitizeW(wp) != com.mgb.keyboard.typing.SpacePlan.W_DEF) {
                var others = 0f; var minO = Float.MAX_VALUE
                for (i in 0 until r4.childCount) { val c = r4.getChildAt(i); if (c !== sb) { val w = (c.layoutParams as LinearLayout.LayoutParams).weight; others += w; if (w < minO) minO = w } }
                val dens = resources.displayMetrics.density
                val rowDp = resources.displayMetrics.widthPixels / dens - 2f * com.mgb.keyboard.typing.EdgePlan.edgeDp(prefs.int("edge_dp", -1))
                val slp = sb.layoutParams as LinearLayout.LayoutParams
                slp.weight = com.mgb.keyboard.typing.SpacePlan.spaceWeight(slp.weight, wp, others, minO, rowDp)
            }
        } catch (_: Throwable) { }
        try {   // v0.17.2 (K2): bottom row height % (pref sp_hpct, 100 = nothing changes): every key of the row
            val hp = prefs.int("sp_hpct", com.mgb.keyboard.typing.SpacePlan.H_DEF)
            if (com.mgb.keyboard.typing.SpacePlan.sanitizeH(hp) != com.mgb.keyboard.typing.SpacePlan.H_DEF) {
                val hpx = dp(com.mgb.keyboard.typing.SpacePlan.heightDp(keyDp(), hp))
                for (i in 0 until r4.childCount) { val c = r4.getChildAt(i); val l = c.layoutParams; if (l != null) { l.height = hpx; c.layoutParams = l } }
            }
        } catch (_: Throwable) { }
        root.addView(r4)
        classicBotRow = r4; classicSpaceBtn = spaceBtn; classicLangBtn = langBtn   // v0.17.6 (K5a.2): the classic bottom row stays as the safety net
        try {   // v0.17.6 / v0.17.19 (L3): custom bottom rows (layers bot / bot_av / bot_pb: only the ones a language shows); the mode key (edit bar OFF) is not part of the model, so it is added here like in the classic row
            val cmm = cmModel
            if (cmm != null && customLetters.isNotEmpty()) {
                val bots = LinkedHashMap<String, CustomRows>()
                val sp = HashMap<String, Button>(); val lg = HashMap<String, Button>()
                for (bid in customBotOf.values.toSet()) {
                    customSpaceBtn = null; customLangBtn = null
                    val bc = CustomRows(customHost, prefs, bid, true)
                    val bb = bc.build(cmm) { row() }
                    if (bb.isNotEmpty()) {
                        val br = bb[0]
                        try { if (prefs.bool("mode_key", true) && !prefs.bool("edit_bar", true)) { val ix = com.mgb.keyboard.layout.LayoutRoute.modeKeyIndex(cmm.layer(bid)?.rows?.firstOrNull()); br.addView(modeKey(null), if (ix < br.childCount) ix else br.childCount) } } catch (_: Throwable) { }
                        root.addView(br)
                        bots[bid] = bc
                        customSpaceBtn?.let { sp[bid] = it }; customLangBtn?.let { lg[bid] = it }
                    }
                }
                customBots = bots; botSpaceBtns = sp; botLangBtns = lg
            }
        } catch (_: Throwable) { customBots = emptyMap(); botSpaceBtns = emptyMap(); botLangBtns = emptyMap() }

        try { refreshLetters() } catch (_: Throwable) { }   // v0.0.4: right labels from the start (Probhat after rebuild / rotate)
        try { JabraOneHand.apply(this, prefs, root) } catch (_: Throwable) { }   // v0.1.0: one-handed mode (setting "onehand")
        return root
    }
}
