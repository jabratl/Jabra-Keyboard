import com.mgb.keyboard.typing.ReplaceEngine;
import com.mgb.keyboard.typing.ReplaceEngine.Opt;
import com.mgb.keyboard.typing.ReplaceEngine.Result;
import com.mgb.keyboard.typing.ReplaceNav;

/** v0.75.0 (Part 2: P5, P6): helpers for Replace and next / jump. Pure Java. */
public class ReplaceNavTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }

    public static void main(String[] x) {
        Opt o = new Opt();
        String s = "cat dog cat bird cat";
        Result r0 = ReplaceEngine.replaceAll(s, "cat", "fox", o);
        t("3 hits", r0.hits.size() == 3);
        // replace hit 1 (index 0) with "fox" and look for the next one
        Result one = ReplaceEngine.replaceNth(s, "cat", "fox", o, 1);
        Result after = ReplaceEngine.replaceAll(one.out, "cat", "fox", o);
        t("2 hits left", after.hits.size() == 2);
        int n = ReplaceNav.indexAfterReplace(after.hits, r0.hits.get(0).start, r0.hits.get(0).repl.length());
        t("next after the first replace = index 0 of the new list (the old 2nd)", n == 0 && after.hits.get(n).start == 8);
        // replacement contains the Find text: it must not be taken again
        String s2 = "a a a";
        Result a0 = ReplaceEngine.replaceAll(s2, "a", "aa", o);
        Result a1 = ReplaceEngine.replaceNth(s2, "a", "aa", o, 1);
        Result a2 = ReplaceEngine.replaceAll(a1.out, "a", "aa", o);   // "aa a a" -> 4 hits (2 in the new text, 2 old)
        int m = ReplaceNav.indexAfterReplace(a2.hits, a0.hits.get(0).start, a0.hits.get(0).repl.length());
        t("skips the 2 'a' of the replacement", a2.hits.size() == 4 && m == 2 && a2.hits.get(m).start == 3);
        // last hit replaced: wrap to 0
        Result l0 = ReplaceEngine.replaceAll(s, "cat", "fox", o);
        Result l1 = ReplaceEngine.replaceNth(s, "cat", "fox", o, 3);
        Result l2 = ReplaceEngine.replaceAll(l1.out, "cat", "fox", o);
        int w = ReplaceNav.indexAfterReplace(l2.hits, l0.hits.get(2).start, l0.hits.get(2).repl.length());
        t("after the last = wrap to 0", w == 0);
        // none left
        Result z = ReplaceEngine.replaceAll("fox", "cat", "fox", o);
        t("no hits left = -1", ReplaceNav.indexAfterReplace(z.hits, 0, 3) == -1);
        t("null = -1", ReplaceNav.indexAfterReplace(null, 0, 3) == -1);
        t("negative numbers are safe", ReplaceNav.indexAfterReplace(r0.hits, -5, -5) == 0);
        // P5
        t("offset whole field", ReplaceNav.fieldOffset(0, 40) == 0);
        t("offset from cursor", ReplaceNav.fieldOffset(1, 40) == 40);
        t("offset to cursor", ReplaceNav.fieldOffset(2, 40) == 0);
        t("offset negative cut", ReplaceNav.fieldOffset(1, -1) == 0);
        t("clamp low", ReplaceNav.clampStep(-3, 4) == 0);
        t("clamp high", ReplaceNav.clampStep(9, 4) == 3);
        t("clamp none", ReplaceNav.clampStep(2, 0) == 0);
        t("clamp inside", ReplaceNav.clampStep(2, 4) == 2);
        System.out.println("ReplaceNavTest " + ok + "/" + (ok + bad) + " ok");
        if (bad > 0) System.exit(1);
    }
}
