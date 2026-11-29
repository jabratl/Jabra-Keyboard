package com.mgb.keyboard.typing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * v0.78.0 (C1 of PLAN_Compact_Replace_UI, PART D): the 10 icon paths of the compact look. 24 x 24 grid, SVG path data (plain text),
 * stroke 1.8, round caps / joins. Circles are written as arcs. The two dots icons are FILLED (no stroke). No Android here (tested by tools/CompactIconDataTest.java).
 * Kotlin draws them with androidx.core.graphics.PathParser (JabraIcons / CompactIcon); the data has no dependency on any parser.
 */
public final class CompactIconData {
    private CompactIconData() { }

    public static final int GRID = 24;
    public static final float STROKE = 1.8f;

    public static final List<String> NAMES = Collections(Arrays.asList(
        "c_project", "c_history", "c_search", "c_swap", "c_plus", "c_dots", "c_dotsv", "c_x", "c_back", "c_caret"));

    private static List<String> Collections(List<String> l) { return java.util.Collections.unmodifiableList(l); }

    /** Path data of [name], or "" when the name is unknown. */
    public static String path(String name) {
        if (name == null) return "";
        switch (name) {
            case "c_project": return "M4 8.5 L12 4 L20 8.5 L12 13 Z M4 12.5 L12 17 L20 12.5 M4 16.5 L12 21 L20 16.5";
            case "c_history": return "M4.5 12 a7.5 7.5 0 1 0 2.2 -5.3 M4 4.5 v4 h4 M12 8 v4.2 l2.8 1.8";
            case "c_search":  return "M5 10.5 a5.5 5.5 0 1 0 11 0 a5.5 5.5 0 1 0 -11 0 M15 15 L19.5 19.5";
            case "c_swap":    return "M5 8 H18 M18 8 L15 5 M18 8 L15 11 M19 16 H6 M6 16 L9 13 M6 16 L9 19";
            case "c_plus":    return "M12 5 V19 M5 12 H19";
            case "c_dots":    return "M4.3 12 a1.2 1.2 0 1 0 2.4 0 a1.2 1.2 0 1 0 -2.4 0 M10.8 12 a1.2 1.2 0 1 0 2.4 0 a1.2 1.2 0 1 0 -2.4 0 M17.3 12 a1.2 1.2 0 1 0 2.4 0 a1.2 1.2 0 1 0 -2.4 0";
            case "c_dotsv":   return "M10.8 5.5 a1.2 1.2 0 1 0 2.4 0 a1.2 1.2 0 1 0 -2.4 0 M10.8 12 a1.2 1.2 0 1 0 2.4 0 a1.2 1.2 0 1 0 -2.4 0 M10.8 18.5 a1.2 1.2 0 1 0 2.4 0 a1.2 1.2 0 1 0 -2.4 0";
            case "c_x":       return "M6.5 6.5 L17.5 17.5 M17.5 6.5 L6.5 17.5";
            case "c_back":    return "M14.5 6 L8.5 12 L14.5 18";
            case "c_caret":   return "M7 10 L12 15 L17 10";
            default: return "";
        }
    }

    /** true = draw with FILL (the dots icons), false = STROKE only. */
    public static boolean filled(String name) { return "c_dots".equals(name) || "c_dotsv".equals(name); }

    /** Default size in dp of an icon (the caret is smaller). */
    public static int sizeDp(String name) { return "c_caret".equals(name) ? 15 : 18; }

    /** Spoken names for TalkBack (A9 / C5). */
    public static String describe(String name) {
        if (name == null) return "";
        switch (name) {
            case "c_project": return "Project";
            case "c_history": return "Recent pairs";
            case "c_search": return "Search";
            case "c_swap": return "Swap Find and With";
            case "c_plus": return "Add";
            case "c_dots": return "More";
            case "c_dotsv": return "Project menu";
            case "c_x": return "Remove";
            case "c_back": return "Back";
            case "c_caret": return "Open";
            default: return "";
        }
    }

    // ------------------------------------------------------------------ tiny validator (used by the test; also a safe guard for Kotlin)

    /** Splits path data into commands. Returns null when the text is not valid for the commands used here (M L H V A Z, upper / lower case). */
    public static List<Object[]> parse(String d) {
        try {
            List<Object[]> out = new ArrayList<Object[]>();
            int i = 0, n = d.length();
            char cmd = 0;
            while (i < n) {
                char c = d.charAt(i);
                if (c == ' ' || c == ',') { i++; continue; }
                if (Character.isLetter(c)) {
                    if ("MmLlHhVvAaZz".indexOf(c) < 0) return null;
                    cmd = c; i++;
                    if (c == 'Z' || c == 'z') { out.add(new Object[] { c, new float[0] }); cmd = 0; }
                    continue;
                }
                if (cmd == 0) return null;
                int need = "Mm".indexOf(cmd) >= 0 || "Ll".indexOf(cmd) >= 0 ? 2 : "HhVv".indexOf(cmd) >= 0 ? 1 : 7;
                float[] a = new float[need];
                for (int k = 0; k < need; k++) {
                    while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++;
                    if ((cmd == 'A' || cmd == 'a') && (k == 3 || k == 4)) {   // flags are one digit
                        if (i >= n) return null;
                        char f = d.charAt(i);
                        if (f != '0' && f != '1') return null;
                        a[k] = f - '0'; i++;
                        continue;
                    }
                    int s = i;
                    if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
                    boolean dot = false, dig = false;
                    while (i < n) {
                        char e = d.charAt(i);
                        if (e >= '0' && e <= '9') { dig = true; i++; }
                        else if (e == '.' && !dot) { dot = true; i++; }
                        else break;
                    }
                    if (!dig) return null;
                    a[k] = Float.parseFloat(d.substring(s, i));
                }
                out.add(new Object[] { cmd, a });
                if (cmd == 'M') cmd = 'L'; else if (cmd == 'm') cmd = 'l';   // extra pairs after M are implicit lines
            }
            return out;
        } catch (Throwable t) { return null; }
    }
}
