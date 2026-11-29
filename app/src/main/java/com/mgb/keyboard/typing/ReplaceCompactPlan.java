package com.mgb.keyboard.typing;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.78.0 (C1 of PLAN_Compact_Replace_UI): pure texts / counts / truncation of the COMPACT Replace look. No Android here
 * (tested by tools/ReplaceCompactPlanTest.java). Never throws, never returns null. Kotlin (ReplaceCompact.kt, ProjectCompact.kt) only builds Views from these answers.
 */
public final class ReplaceCompactPlan {
    private ReplaceCompactPlan() { }

    public static final String DOT = " \u00B7 ";
    public static final String ARROW = "  \u2192  ";

    /** Mode pill: "Text" | "Word" | "Regex" + (n > 0 ? " . n" : ""). n = ReplaceOpts.activeCount. */
    public static String pillText(ReplaceEngine.Opt o, int protectCount) {
        try {
            ReplaceEngine.Opt a = o == null ? new ReplaceEngine.Opt() : o;
            int m = Math.max(0, Math.min(2, a.mode));
            int n = ReplaceOpts.activeCount(a, protectCount);
            return ReplaceEngine.MODE_NAMES[m] + (n > 0 ? DOT + n : "");
        } catch (Throwable t) { return "Text"; }
    }

    /** Spoken name of the pill. */
    public static String pillDesc(ReplaceEngine.Opt o, int protectCount) {
        try {
            ReplaceEngine.Opt a = o == null ? new ReplaceEngine.Opt() : o;
            int n = ReplaceOpts.activeCount(a, protectCount);
            return "Search mode " + ReplaceEngine.MODE_NAMES[Math.max(0, Math.min(2, a.mode))] + (n > 0 ? ", " + n + " options on" : "") + ". Opens the options";
        } catch (Throwable t) { return "Search options"; }
    }

    /**
     * Status line (left side). Same words as the Clean look: a message wins, then "Type a word to find", "That pattern is not valid",
     * "No match", "N matches" + (keepOn ? " . keeps case" : "").  total = max(count, hits).
     */
    public static String status(int total, String msgText, boolean keepOn, boolean findEmpty, boolean err) {
        try {
            if (msgText != null && msgText.length() > 0) return msgText;
            if (findEmpty) return "Type a word to find";
            if (err) return "That pattern is not valid";
            if (total <= 0) return "No match";
            return total + (total == 1 ? " match" : " matches") + (keepOn ? DOT + "keeps case" : "");
        } catch (Throwable t) { return ""; }
    }

    /** Label of the big button: "Replace all . N" (N = changed when some hits were skipped by the user, else count), or "Sure? Replace all". */
    public static String allLabel(int count, int changed, int skippedByUser, boolean ask) {
        try {
            if (ask) return "Sure? Replace all";
            int n = skippedByUser > 0 ? changed : count;
            return n > 0 ? "Replace all" + DOT + n : "Replace all";
        } catch (Throwable t) { return "Replace all"; }
    }

    /** The number shown in "Replace all . N" (0 = none). */
    public static int allNumber(int count, int changed, int skippedByUser) {
        int n = skippedByUser > 0 ? changed : count;
        return Math.max(0, n);
    }

    /** One term row: wrong = first wrong form, more = " +n" when there are more forms ("" otherwise), right = the right form. */
    public static final class Term {
        public String wrong = "", more = "", right = "";
        /** wrong + more + ARROW + right as one plain text (for contentDescription / tests). */
        public String plain() { return wrong + more + ARROW + right; }
    }

    public static Term termLine(List<String> forms, String to) {
        Term t = new Term();
        try {
            int n = forms == null ? 0 : forms.size();
            if (n > 0 && forms.get(0) != null) t.wrong = forms.get(0);
            if (n > 1) t.more = " +" + (n - 1);
            t.right = to == null ? "" : to;
        } catch (Throwable e) { }
        return t;
    }

    /** How the width of a term row is shared: the wrong part may use at most WRONG_SHARE_PCT percent before it is cut (A4b). */
    public static final int WRONG_SHARE_PCT = 55;
    /** Layout weights for the two text views of a term row (wrong : right = 11 : 9). */
    public static final float W_WRONG = 11f, W_RIGHT = 9f;

    /** Project chip text on screen 1 / 2 / 3: the name, or "No project". Long names are cut with an ellipsis by the TextView itself. */
    public static String projectChipText(String name) {
        try { return name == null || name.trim().length() == 0 ? "No project" : name.trim(); } catch (Throwable t) { return "No project"; }
    }

    /** "Fix" (n == 0, soft style) or "Fix . n" (accent style). */
    public static String fixChipText(int n) { return n > 0 ? "Fix" + DOT + n : "Fix"; }

    /** true = the Fix chip uses the soft accent style (nothing to fix); false = full accent. */
    public static boolean fixIsSoft(int n) { return n <= 0; }

    /** Fix chip is hidden when no project is selected. */
    public static boolean fixVisible(String projectName) { return projectName != null && projectName.trim().length() > 0; }

    /** Right side of the status line: scope word for the link "Field v". */
    public static String scopeWord(boolean usedSel, int part) {
        return usedSel ? "Selection" : part == 1 ? "From cursor" : part == 2 ? "To cursor" : "Field";
    }

    /** Recent popover: rows shown (max RecentPairs.MAX) as "find -> with" labels (cut by RecentPairs.label). */
    public static List<String> recentLabels(List<RecentPairs.Pair> pairs) {
        List<String> out = new ArrayList<String>();
        try {
            if (pairs == null) return out;
            for (RecentPairs.Pair p : pairs) { if (out.size() >= RecentPairs.MAX) break; out.add(RecentPairs.label(p, 26)); }
        } catch (Throwable t) { }
        return out;
    }

    public static final String RECENT_EMPTY = "No pair yet. Every Replace you do is added here.";
    public static final String RECENT_NOTE = "Tap = fill Find + With. x = remove one.";

    /** Heights (dp) of the compact screen 1. Used by the test to prove the 205-220 dp budget. */
    public static final int H_PAD = 8, H_BAR = 36, H_GAP = 6, H_FIELD = 44, H_STATUS = 28, H_GAP_SMALL = 4;
    public static int screen1HeightDp() {
        return H_PAD + H_BAR + H_GAP + H_FIELD + H_GAP + H_FIELD + H_GAP + H_BAR + H_GAP_SMALL + H_STATUS + H_PAD;
    }

    /** Pref key of the compact look (default OFF in v0.79 / v0.80). */
    public static final String PREF = "rp_compact";
}
