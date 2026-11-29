import com.mgb.keyboard.typing.ReplaceCardKeys;
import com.mgb.keyboard.typing.ReplaceEngine;
import com.mgb.keyboard.typing.ReplaceEngine.Opt;
import java.util.List;

/** v0.75.0 (Part 2: P1, P2, P3): keys and chips of the typing card. Pure Java. */
public class ReplaceCardKeysTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }
    static void eq(String n, String got, String want) { if (want.equals(got)) ok++; else { bad++; System.out.println("FAIL: " + n + "\n   got : [" + got + "]\n   want: [" + want + "]"); } }

    public static void main(String[] x) {
        // P1
        List<ReplaceCardKeys.Key> sp = ReplaceCardKeys.spaceKeys();
        t("2 space keys", sp.size() == 2);
        eq("key 1 text", sp.get(0).text, "\\n"); eq("key 2 text", sp.get(1).text, "\\t");
        Opt o = new Opt();
        t("text mode, escapes OFF: \\n needs ON", ReplaceCardKeys.needsEscapes(o, "\\n"));
        t("text mode, escapes OFF: \\t needs ON", ReplaceCardKeys.needsEscapes(o, "\\t"));
        t("other text needs nothing", !ReplaceCardKeys.needsEscapes(o, "a"));
        o.escapes = true;
        t("escapes already ON", !ReplaceCardKeys.needsEscapes(o, "\\n"));
        Opt r = new Opt(); r.mode = ReplaceEngine.MODE_REGEX;
        t("regex mode reads \\n itself", !ReplaceCardKeys.needsEscapes(r, "\\n"));
        t("null safe", !ReplaceCardKeys.needsEscapes(null, "\\n") && !ReplaceCardKeys.needsEscapes(o, null));
        // typed \n really is a new line in the engine once escapes is ON
        Opt w = new Opt(); w.escapes = true;
        eq("engine: a\\nb with escapes", ReplaceEngine.replaceAll("x", "x", "a\\nb", w).out, "a\nb");
        eq("engine: tab", ReplaceEngine.replaceAll("x", "x", "a\\tb", w).out, "a\tb");
        // P2
        List<ReplaceCardKeys.Key> rk = ReplaceCardKeys.regexKeys();
        t("6 regex keys", rk.size() == 6);
        eq("regex order", rk.get(0).label + " " + rk.get(1).label + " " + rk.get(2).label + " " + rk.get(3).label + " " + rk.get(4).label + " " + rk.get(5).label, ".* \\d \\b ( ) [ ] |");
        t("( ) puts () and goes back 1", rk.get(3).text.equals("()") && rk.get(3).back == 1);
        t("[ ] puts [] and goes back 1", rk.get(4).text.equals("[]") && rk.get(4).back == 1);
        t("others do not move the caret", rk.get(0).back == 0 && rk.get(1).back == 0 && rk.get(2).back == 0 && rk.get(5).back == 0);
        t("caretAfter ( )", ReplaceCardKeys.caretAfter(5, rk.get(3)) == 4);
        t("caretAfter never below 0", ReplaceCardKeys.caretAfter(0, rk.get(3)) == 0);
        t("regex row only in regex mode", ReplaceCardKeys.showRegexRow(r) && !ReplaceCardKeys.showRegexRow(new Opt()) && !ReplaceCardKeys.showRegexRow(null));
        // every helper text is a valid regex piece in a pair, and the real engine accepts what the keys build
        Opt rg = new Opt(); rg.mode = ReplaceEngine.MODE_REGEX;
        eq("regex \\d+ built from keys", ReplaceEngine.replaceAll("a12b", "\\d" + "+", "#", rg).out, "a#b");
        eq("regex ( ) key pair", ReplaceEngine.replaceAll("abab", "(" + "ab" + ")", "[$1]", rg).out, "[ab][ab]");
        eq("regex [ ] key pair", ReplaceEngine.replaceAll("a-b", "[" + "-" + "]", "+", rg).out, "a+b");
        eq("regex \\b key", ReplaceEngine.replaceAll("cat concat", "\\b" + "cat", "dog", rg).out, "dog concat");
        eq("regex .* key", ReplaceEngine.replaceAll("a1b", "a" + ".*", "Z", rg).out, "Z");
        // P3
        Opt c = new Opt();
        t("all off", !ReplaceCardKeys.isOn(c, "aa") && !ReplaceCardKeys.isOn(c, "whole") && !ReplaceCardKeys.isOn(c, "regex") && !ReplaceCardKeys.isOn(c, "keep"));
        eq("label off", ReplaceCardKeys.chipLabel(c, "aa"), "Aa");
        t("toggle aa", ReplaceCardKeys.toggle(c, "aa") && c.matchCase);
        eq("label on", ReplaceCardKeys.chipLabel(c, "aa"), "\u2713 Aa");
        t("keep ON turns Aa OFF (same as the panel)", ReplaceCardKeys.toggle(c, "keep") && c.keepCase && !c.matchCase);
        eq("keep label", ReplaceCardKeys.chipLabel(c, "keep"), "\u2713 Keep");
        t("keep OFF again", ReplaceCardKeys.toggle(c, "keep") && !c.keepCase);
        t("whole ON", ReplaceCardKeys.toggle(c, "whole") && c.mode == ReplaceEngine.MODE_WORD && ReplaceCardKeys.isOn(c, "whole"));
        t("whole OFF = text", ReplaceCardKeys.toggle(c, "whole") && c.mode == ReplaceEngine.MODE_TEXT);
        t("regex ON", ReplaceCardKeys.toggle(c, "regex") && c.mode == ReplaceEngine.MODE_REGEX && ReplaceCardKeys.isOn(c, "regex") && !ReplaceCardKeys.isOn(c, "whole"));
        t("whole while regex = word", ReplaceCardKeys.toggle(c, "whole") && c.mode == ReplaceEngine.MODE_WORD && !ReplaceCardKeys.isOn(c, "regex"));
        t("regex OFF", ReplaceCardKeys.toggle(c, "regex") && ReplaceCardKeys.toggle(c, "regex") && c.mode == ReplaceEngine.MODE_TEXT);
        t("unknown id", !ReplaceCardKeys.toggle(c, "zzz") && !ReplaceCardKeys.toggle(null, "aa") && !ReplaceCardKeys.toggle(c, null));
        t("4 chips", ReplaceCardKeys.chipIds().size() == 4);
        // the chips never change the packed value of a fresh Opt unless used
        t("pack(new Opt()) still 0", ReplaceEngine.pack(new Opt()) == 0);
        Opt p = new Opt(); ReplaceCardKeys.toggle(p, "whole"); ReplaceCardKeys.toggle(p, "keep");
        Opt q = ReplaceEngine.unpack(ReplaceEngine.pack(p));
        t("pack round trip after chips", q.mode == ReplaceEngine.MODE_WORD && q.keepCase);
        System.out.println("ReplaceCardKeysTest " + ok + "/" + (ok + bad) + " ok");
        if (bad > 0) System.exit(1);
    }
}
