package com.mgb.keyboard.typing;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.75.0 (PLAN_SmartCase_Next Part 2: P1, P2, P3): pure model of the extra keys of the typing card in the floating Replace window
 * (shown while the MAIN keyboard types into Find / With). No Android here (tested by tools/ReplaceCardKeysTest.java).
 *  - P1: [\n] [\t] keys. They put the escape text \n / \t into the field (visible and editable in the one-line card). In Text / Word mode the engine
 *    reads them only when the "\n as new line" option (Opt.escapes) is ON, so the first tap turns it ON (needsEscapes), the same as the small keyboard did.
 *  - P2: regex helper keys (only while Regex mode is ON): .*  \d  \b  ( )  [ ]  |   ("( )" and "[ ]" put the pair in and leave the caret between).
 *  - P3: option chips: Aa, Whole, Regex, Keep (same state changes as the chips of the panel; ReplaceOpts.toggle for Aa / Keep).
 */
public final class ReplaceCardKeys {
    private ReplaceCardKeys() { }

    public static final String NL = "\\n", TAB = "\\t";
    public static final String C_AA = "aa", C_WHOLE = "whole", C_REGEX = "regex", C_KEEP = "keep";

    /** One helper key: [text] is typed at the caret, then the caret moves [back] characters to the left. */
    public static final class Key {
        public final String label, text;
        public final int back;
        Key(String label, String text, int back) { this.label = label; this.text = text; this.back = back; }
    }

    /** The two white-space keys (P1). */
    public static List<Key> spaceKeys() {
        List<Key> l = new ArrayList<Key>();
        l.add(new Key("\\n", NL, 0));
        l.add(new Key("\\t", TAB, 0));
        return l;
    }

    /** The regex helper keys (P2), in the order of the plan. */
    public static List<Key> regexKeys() {
        List<Key> l = new ArrayList<Key>();
        l.add(new Key(".*", ".*", 0));
        l.add(new Key("\\d", "\\d", 0));
        l.add(new Key("\\b", "\\b", 0));
        l.add(new Key("( )", "()", 1));
        l.add(new Key("[ ]", "[]", 1));
        l.add(new Key("|", "|", 0));
        return l;
    }

    /** The regex row is shown only in Regex mode. */
    public static boolean showRegexRow(ReplaceEngine.Opt o) { return o != null && o.mode == ReplaceEngine.MODE_REGEX; }

    /** True = typing [text] (\n or \t) needs the "\n as new line" option turned ON first (Text / Word mode only; Regex reads \n by itself). */
    public static boolean needsEscapes(ReplaceEngine.Opt o, String text) {
        if (o == null || text == null) return false;
        return (NL.equals(text) || TAB.equals(text)) && o.mode != ReplaceEngine.MODE_REGEX && !o.escapes;
    }

    /** New caret after typing [k] at [caret] when the text grew to [afterTypeCaret] (= caret + text length): moves back by k.back, never below 0. */
    public static int caretAfter(int afterTypeCaret, Key k) {
        return Math.max(0, afterTypeCaret - (k == null ? 0 : k.back));
    }

    public static boolean isOn(ReplaceEngine.Opt o, String id) {
        if (o == null || id == null) return false;
        if (C_AA.equals(id)) return o.matchCase;
        if (C_KEEP.equals(id)) return o.keepCase;
        if (C_WHOLE.equals(id)) return o.mode == ReplaceEngine.MODE_WORD;
        if (C_REGEX.equals(id)) return o.mode == ReplaceEngine.MODE_REGEX;
        return false;
    }

    /** Chip ids in the order of the card. */
    public static List<String> chipIds() {
        List<String> l = new ArrayList<String>();
        l.add(C_AA); l.add(C_WHOLE); l.add(C_REGEX); l.add(C_KEEP);
        return l;
    }

    public static String chipLabel(ReplaceEngine.Opt o, String id) {
        String n = C_AA.equals(id) ? "Aa" : C_WHOLE.equals(id) ? "Whole" : C_REGEX.equals(id) ? "Regex" : C_KEEP.equals(id) ? "Keep" : "";
        return (isOn(o, id) ? "\u2713 " : "") + n;
    }

    /** Applies one chip. Aa / Keep = ReplaceOpts.toggle (Keep ON turns Aa OFF). Whole / Regex switch the mode (second tap = Text). false = unknown id. */
    public static boolean toggle(ReplaceEngine.Opt o, String id) {
        if (o == null || id == null) return false;
        if (C_AA.equals(id)) return ReplaceOpts.toggle(o, ReplaceOpts.AA);
        if (C_KEEP.equals(id)) return ReplaceOpts.toggle(o, ReplaceOpts.KEEP);
        if (C_WHOLE.equals(id)) { o.mode = o.mode == ReplaceEngine.MODE_WORD ? ReplaceEngine.MODE_TEXT : ReplaceEngine.MODE_WORD; return true; }
        if (C_REGEX.equals(id)) { o.mode = o.mode == ReplaceEngine.MODE_REGEX ? ReplaceEngine.MODE_TEXT : ReplaceEngine.MODE_REGEX; return true; }
        return false;
    }
}
