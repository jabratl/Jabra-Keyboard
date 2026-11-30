package com.mgb.keyboard

/**
 * v0.68.0 (MAINKB): the bridge that lets the MAIN keyboard type into the Find / With line of Find & Replace
 * (instead of the small keyboard drawn inside the Replace panel).
 *
 * While ReplacePanel has installed a [Sink], MgbIme sends typed text, Backspace, Enter, the Avro word in progress and the
 * toolbar Paste to the sink and NOT to the app's text field. No sink = every function here returns false = MgbIme works exactly as before.
 * Nothing is stored. The sink is removed on Done, when the keyboard hides, when another panel opens, or when ReplacePanel is rebuilt.
 */
object ReplaceMainKb {

    interface Sink {
        fun onType(s: String)
        fun onBack()
        fun onBackWord()
        fun onEnter()
        fun onCompose(s: String)   // the Avro word being typed ("" = none): shown, not yet part of the field
        fun onEdit(kind: String)   // toolbar action (paste / plain are used, the rest is ignored so the app's text is never touched)
        fun onAbort()              // keyboard hidden / another panel opened: leave the typing state (no redraw)
    }

    /** v0.69.0 (MAINKB 3): one button of the typing card in the floating window. */
    class Btn(@JvmField val label: String, @JvmField val primary: Boolean, @JvmField val onClick: () -> Unit)

    /**
     * v0.69.0 (MAINKB 3): what used to sit beside the small keyboard (the typed line, Paste / Clear / Add / Done) is drawn in the FLOATING window
     * while the main keyboard types. [only] = no preview below the card (project fields: Search, New project, Keep as is, Term, Rename).
     * [valueView] is filled by the window so the typed line can be updated at once, without redrawing the window.
     */
    class Card(@JvmField val label: String, @JvmField val value: CharSequence, @JvmField val rows: List<List<Btn>>, @JvmField val only: Boolean) {
        @JvmField var valueView: android.widget.TextView? = null
        /** v0.84.0 (TAPCARET): a touch on the typed line gives the character boundary of the SHOWN text that was touched; the panel moves the caret there. null = touch does nothing. */
        @JvmField var onCaret: ((Int) -> Unit)? = null
    }

    @JvmStatic var sink: Sink? = null

    @JvmStatic fun active(): Boolean = sink != null

    @JvmStatic fun type(s: String): Boolean { val k = sink ?: return false; try { k.onType(s) } catch (_: Throwable) { }; return true }
    @JvmStatic fun back(): Boolean { val k = sink ?: return false; try { k.onBack() } catch (_: Throwable) { }; return true }
    @JvmStatic fun backWord(): Boolean { val k = sink ?: return false; try { k.onBackWord() } catch (_: Throwable) { }; return true }
    @JvmStatic fun enter(): Boolean { val k = sink ?: return false; try { k.onEnter() } catch (_: Throwable) { }; return true }
    @JvmStatic fun compose(s: String): Boolean { val k = sink ?: return false; try { k.onCompose(s) } catch (_: Throwable) { }; return true }
    @JvmStatic fun edit(kind: String): Boolean { val k = sink ?: return false; try { k.onEdit(kind) } catch (_: Throwable) { }; return true }

    @JvmStatic fun abort() {
        val k = sink ?: return
        sink = null
        try { k.onAbort() } catch (_: Throwable) { }
    }
}
