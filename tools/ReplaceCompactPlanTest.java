import com.mgb.keyboard.typing.RecentPairs;
import com.mgb.keyboard.typing.ReplaceCompactPlan;
import com.mgb.keyboard.typing.ReplaceEngine;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** v0.78.0 (C1): tests of the pure compact Replace plan (typing/ReplaceCompactPlan.java). */
public class ReplaceCompactPlanTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }
    static final String D = " \u00B7 ";

    public static void main(String[] x) {
        // ---- pill text: every mode x option count
        for (int m = 0; m < 3; m++) {
            ReplaceEngine.Opt o = new ReplaceEngine.Opt();
            o.mode = m;
            t("pill mode " + m + " no options", ReplaceCompactPlan.pillText(o, 0).equals(ReplaceEngine.MODE_NAMES[m]));
            o.matchCase = true;
            t("pill mode " + m + " one option", ReplaceCompactPlan.pillText(o, 0).equals(ReplaceEngine.MODE_NAMES[m] + D + "1"));
            t("pill mode " + m + " + never list", ReplaceCompactPlan.pillText(o, 4).equals(ReplaceEngine.MODE_NAMES[m] + D + "2"));
        }
        ReplaceEngine.Opt w = new ReplaceEngine.Opt();
        w.mode = ReplaceEngine.MODE_WORD; w.smart = true; w.keepCase = true;
        t("pill Word 2 (the mock)", ReplaceCompactPlan.pillText(w, 0).equals("Word" + D + "2"));
        w.mode = ReplaceEngine.MODE_REGEX;
        t("pill Regex ignores Smart", ReplaceCompactPlan.pillText(w, 0).equals("Regex" + D + "1"));
        t("pill null opt", ReplaceCompactPlan.pillText(null, 0).equals("Text"));
        t("pill only never list", ReplaceCompactPlan.pillText(new ReplaceEngine.Opt(), 2).equals("Text" + D + "1"));
        ReplaceEngine.Opt bm = new ReplaceEngine.Opt(); bm.mode = 99;
        t("pill bad mode is clamped", ReplaceCompactPlan.pillText(bm, 0).equals("Regex"));
        t("pill desc", ReplaceCompactPlan.pillDesc(w, 0).startsWith("Search mode Regex, 1 options on"));

        // ---- status line, every state of A8
        t("status: no Find yet", ReplaceCompactPlan.status(0, "", false, true, false).equals("Type a word to find"));
        t("status: no match", ReplaceCompactPlan.status(0, "", false, false, false).equals("No match"));
        t("status: error", ReplaceCompactPlan.status(0, "", false, false, true).equals("That pattern is not valid"));
        t("status: 1 match", ReplaceCompactPlan.status(1, "", false, false, false).equals("1 match"));
        t("status: 12 matches keeps case", ReplaceCompactPlan.status(12, "", true, false, false).equals("12 matches" + D + "keeps case"));
        t("status: message wins", ReplaceCompactPlan.status(12, "Replaced 12", true, false, false).equals("Replaced 12"));
        t("status: message wins over empty Find", ReplaceCompactPlan.status(0, "Clipboard is empty", false, true, false).equals("Clipboard is empty"));
        t("status: null message", ReplaceCompactPlan.status(3, null, false, false, false).equals("3 matches"));
        t("status: negative total", ReplaceCompactPlan.status(-1, "", false, false, false).equals("No match"));

        // ---- Replace all . N
        t("all: no hits", ReplaceCompactPlan.allLabel(0, 0, 0, false).equals("Replace all"));
        t("all: 12", ReplaceCompactPlan.allLabel(12, 12, 0, false).equals("Replace all" + D + "12"));
        t("all: skipped by user uses changed", ReplaceCompactPlan.allLabel(12, 9, 3, false).equals("Replace all" + D + "9"));
        t("all: skipped all = plain", ReplaceCompactPlan.allLabel(5, 0, 5, false).equals("Replace all"));
        t("all: ask", ReplaceCompactPlan.allLabel(12, 12, 0, true).equals("Sure? Replace all"));
        t("all: number", ReplaceCompactPlan.allNumber(12, 9, 3) == 9 && ReplaceCompactPlan.allNumber(12, 12, 0) == 12 && ReplaceCompactPlan.allNumber(-3, 0, 0) == 0);

        // ---- term line: 1 / 3 forms, long, Bangla, empty
        ReplaceCompactPlan.Term t1 = ReplaceCompactPlan.termLine(Arrays.asList("btw"), "by the way");
        t("term 1 form", t1.wrong.equals("btw") && t1.more.equals("") && t1.right.equals("by the way"));
        ReplaceCompactPlan.Term t3 = ReplaceCompactPlan.termLine(Arrays.asList("gaam", "geme", "gome"), "game");
        t("term 3 forms", t3.wrong.equals("gaam") && t3.more.equals(" +2") && t3.right.equals("game") && t3.plain().equals("gaam +2" + ReplaceCompactPlan.ARROW + "game"));
        StringBuilder lg = new StringBuilder(); for (int i = 0; i < 300; i++) lg.append('x');
        ReplaceCompactPlan.Term tl = ReplaceCompactPlan.termLine(Arrays.asList(lg.toString()), lg.toString());
        t("term long text is not cut by the plan (the TextView ellipsizes)", tl.wrong.length() == 300 && tl.right.length() == 300);
        ReplaceCompactPlan.Term tb = ReplaceCompactPlan.termLine(Arrays.asList("\u0997\u09BE\u09AE", "\u0997\u09C7\u09AE"), "\u0997\u09C7\u09AE\u09B8");
        t("term Bangla", tb.wrong.equals("\u0997\u09BE\u09AE") && tb.more.equals(" +1") && tb.right.equals("\u0997\u09C7\u09AE\u09B8"));
        ReplaceCompactPlan.Term te = ReplaceCompactPlan.termLine(new ArrayList<String>(), null);
        t("term empty / null", te.wrong.equals("") && te.more.equals("") && te.right.equals(""));
        ReplaceCompactPlan.Term tn = ReplaceCompactPlan.termLine(null, "r");
        t("term null forms", tn.wrong.equals("") && tn.right.equals("r"));
        ReplaceCompactPlan.Term tnl = ReplaceCompactPlan.termLine(Arrays.asList((String) null, "b"), "r");
        t("term null first form", tnl.wrong.equals("") && tnl.more.equals(" +1"));
        t("term layout constants", ReplaceCompactPlan.WRONG_SHARE_PCT == 55 && ReplaceCompactPlan.W_WRONG == 11f && ReplaceCompactPlan.W_RIGHT == 9f);

        // ---- chips
        t("project chip", ReplaceCompactPlan.projectChipText("grandpa dimension").equals("grandpa dimension") && ReplaceCompactPlan.projectChipText("").equals("No project") && ReplaceCompactPlan.projectChipText(null).equals("No project") && ReplaceCompactPlan.projectChipText("  ").equals("No project"));
        t("fix chip", ReplaceCompactPlan.fixChipText(0).equals("Fix") && ReplaceCompactPlan.fixChipText(10).equals("Fix" + D + "10") && ReplaceCompactPlan.fixChipText(-1).equals("Fix"));
        t("fix soft when 0", ReplaceCompactPlan.fixIsSoft(0) && !ReplaceCompactPlan.fixIsSoft(3));
        t("fix hidden without project", !ReplaceCompactPlan.fixVisible("") && !ReplaceCompactPlan.fixVisible(null) && ReplaceCompactPlan.fixVisible("A"));
        t("scope word", ReplaceCompactPlan.scopeWord(true, 0).equals("Selection") && ReplaceCompactPlan.scopeWord(false, 1).equals("From cursor") && ReplaceCompactPlan.scopeWord(false, 2).equals("To cursor") && ReplaceCompactPlan.scopeWord(false, 0).equals("Field"));

        // ---- recent labels
        List<RecentPairs.Pair> ps = new ArrayList<RecentPairs.Pair>();
        for (int i = 0; i < 14; i++) ps.add(new RecentPairs.Pair("find" + i, "with" + i));
        t("recent: at most 10 rows", ReplaceCompactPlan.recentLabels(ps).size() == 10);
        t("recent: label has both texts", ReplaceCompactPlan.recentLabels(ps).get(0).contains("find0") && ReplaceCompactPlan.recentLabels(ps).get(0).contains("with0"));
        t("recent: null / empty", ReplaceCompactPlan.recentLabels(null).isEmpty() && ReplaceCompactPlan.recentLabels(new ArrayList<RecentPairs.Pair>()).isEmpty());
        List<RecentPairs.Pair> lp = new ArrayList<RecentPairs.Pair>();
        StringBuilder big = new StringBuilder(); for (int i = 0; i < 100; i++) big.append('a');
        lp.add(new RecentPairs.Pair(big.toString(), big.toString()));
        t("recent: long pair is cut", ReplaceCompactPlan.recentLabels(lp).get(0).length() < 80);

        // ---- height budget. Plan A1 said 205-220 dp with a 20 dp status line; the status LINKS need a 28 dp touch row, so the honest total is 226 dp (still ~30 % below today's ~320 dp)
        int h = ReplaceCompactPlan.screen1HeightDp();
        t("screen 1 height 205-230 dp (" + h + ")", h >= 205 && h <= 230);
        t("screen 1 is clearly shorter than today (320 dp)", h <= 320 * 0.75);
        t("pref key", ReplaceCompactPlan.PREF.equals("rp_compact"));

        System.out.println("ReplaceCompactPlanTest: " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
