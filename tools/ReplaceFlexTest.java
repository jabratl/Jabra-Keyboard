import com.mgb.keyboard.typing.ReplaceEngine;
import com.mgb.keyboard.typing.ReplaceEngine.Opt;
import com.mgb.keyboard.typing.ReplaceEngine.Result;

/** v0.72.0 (Step 2 of PLAN_SmartCase_Next): Flex (separators) and Plural / possessive ending. Pure Java engine test. */
public class ReplaceFlexTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }
    static void eq(String n, String got, String want) { if (want.equals(got)) ok++; else { bad++; System.out.println("FAIL: " + n + "\n   got : [" + got + "]\n   want: [" + want + "]"); } }

    static Opt flex(int mode) { Opt o = new Opt(); o.mode = mode; o.flex = true; return o; }
    static String run(String text, String find, String with, Opt o) { return ReplaceEngine.replaceAll(text, find, with, o).out; }

    public static void main(String[] x) {
        // ---- defaults / pack
        t("pack(new Opt()) == 0", ReplaceEngine.pack(new Opt()) == 0);
        Opt q = new Opt(); q.flex = true; q.suffix = true; q.article = true; q.keepCase = true; q.mode = 1;
        Opt u = ReplaceEngine.unpack(ReplaceEngine.pack(q));
        t("pack round trip (flex, suffix, article, keep, word)", u.flex && u.suffix && u.article && u.keepCase && u.mode == 1 && !u.list && !u.smart && !u.matchCase);
        t("bits 256 / 512 / 1024", ReplaceEngine.pack(q) == (1 | 32 | 256 | 512 | 1024));
        t("old stored values stay off", !ReplaceEngine.unpack(32 | 64 | 128 | 4).flex && !ReplaceEngine.unpack(255).suffix && !ReplaceEngine.unpack(255).article);
        t("old golden pack values unchanged", ReplaceEngine.pack(ReplaceEngine.unpack(165)) == 165 && ReplaceEngine.pack(ReplaceEngine.unpack(32)) == 32);
        Opt c = q.copy();
        t("copy() copies flex / suffix / article", c.flex && c.suffix && c.article);

        // ---- flex off = old behaviour
        eq("flex OFF: hyphen is not found", run("a secret-world here", "secret world", "mystery world", new Opt()), "a secret-world here");

        // ---- separators
        eq("hyphen", run("the secret-world door", "secret world", "mystery world", flex(0)), "the mystery-world door");
        eq("underscore", run("the secret_world door", "secret world", "mystery world", flex(0)), "the mystery_world door");
        eq("3 spaces", run("the secret   world door", "secret world", "mystery world", flex(0)), "the mystery   world door");
        eq("new line", run("the secret\nworld door", "secret world", "mystery world", flex(0)), "the mystery\nworld door");
        eq("tab", run("the secret\tworld door", "secret world", "mystery world", flex(0)), "the mystery\tworld door");
        eq("NBSP", run("the secret\u00A0world door", "secret world", "mystery world", flex(0)), "the mystery\u00A0world door");
        eq("single space still works", run("the secret world door", "secret world", "mystery world", flex(0)), "the mystery world door");
        eq("no match for secretworld", run("the secretworld door", "secret world", "mystery world", flex(0)), "the secretworld door");
        eq("rep with other word count is as typed", run("a secret-world b", "secret world", "mystery land of fire", flex(0)), "a mystery land of fire b");
        eq("rep without spaces is as typed", run("a secret-world b", "secret world", "Xanadu", flex(0)), "a Xanadu b");
        eq("rep with a typed hyphen stays", run("a secret_world b", "secret world", "mystery-world", flex(0)), "a mystery-world b");
        eq("Find with explicit hyphen is NOT flexible", run("secret world and secret-world", "secret-world", "mystery world", flex(0)), "secret world and mystery world");
        eq("leading / trailing space of Find stay literal", run("x-the-y the z", " the ", "|", flex(0)), "x-the-y|z");
        eq("only spaces in Find: no flex", run("a-b a b", " ", "_", flex(0)), "a-b_a_b");
        eq("3 words", run("one-two_three", "one two three", "uno dos tres", flex(0)), "uno-dos_tres");
        eq("double space in Find is one separator", run("secret-world", "secret  world", "mystery world", flex(0)), "mystery-world");
        eq("double space typed in rep survives plain spaces", run("secret world", "secret world", "mystery  world", flex(0)), "mystery  world");

        // ---- word mode + case
        Opt w = flex(1);
        eq("word mode hyphen", run("a secret-world, secretworld", "secret world", "mystery world", w), "a mystery-world, secretworld");
        eq("word mode: not inside a longer word", run("xsecret-world secret-worldy", "secret world", "mystery world", w), "xsecret-world secret-worldy");
        Opt k = flex(0); k.keepCase = true;
        eq("keep case: Secret-World", run("the Secret-World door", "secret world", "mystery world", k), "the Mystery-World door");
        eq("keep case: SECRET_WORLD", run("the SECRET_WORLD door", "secret world", "mystery world", k), "the MYSTERY_WORLD door");
        eq("keep case: Secret   World", run("Secret   World", "secret world", "mystery world", k), "Mystery   World");
        eq("keep case: Secret world", run("Secret world", "secret world", "mystery world", k), "Mystery world");

        // ---- protect list
        Opt pr = flex(0); pr.protect = new java.util.ArrayList<String>(); pr.protect.add("Secret-World Inc");
        Result rp = ReplaceEngine.replaceAll("Secret-World Inc and secret-world", "secret world", "mystery world", pr);
        eq("protect list still works", rp.out, "Secret-World Inc and mystery-world");
        t("protect: 1 kept", rp.skipped == 1 && rp.count == 1);

        // ---- list mode and regex mode
        Opt l = flex(0); l.list = true;
        eq("list mode: each part flexible", run("big-cat and little_dog and x", "big cat|little dog", "pet", l), "pet and pet and x");
        Opt re = flex(2);
        eq("regex mode: flex does nothing", run("secret-world secret world", "secret world", "X", re), "secret-world X");
        Opt sm = flex(0); sm.smart = true;
        t("names mode: flex ignored (smart rules)", !run("a Xiao Yan b", "Xiao Yan", "Q", sm).contains("Xiao"));

        // ---- counts
        Result rc = ReplaceEngine.replaceAll("secret world, secret-world, secret_world", "secret world", "m w", flex(0));
        t("hits count equals replacements", rc.count == 3 && rc.changed == 3 && rc.edits.size() == 3 && rc.hits.size() == 3);
        eq("edits give the same text", applyEdits("secret world, secret-world, secret_world", rc), rc.out);

        // ---- carrySeparators unit
        eq("carry: same words", ReplaceEngine.carrySeparators("secret-world", "mystery world"), "mystery-world");
        eq("carry: found starts with separator", ReplaceEngine.carrySeparators("-secret-world", "mystery world"), "mystery world");
        eq("carry: null safe", String.valueOf(ReplaceEngine.carrySeparators(null, "a b")), "a b");

        // ---- PLURAL / possessive (word mode)
        Opt s = new Opt(); s.mode = 1; s.suffix = true;
        eq("suffix off by default: worlds not found", run("secret worlds", "secret world", "mystery land", conf(1)), "secret worlds");
        eq("plural s", run("two secret worlds here", "secret world", "mystery land", s), "two mystery lands here");
        eq("plural y > ies", run("two secret worlds here", "secret world", "mystery city", s), "two mystery cities here");
        eq("plural vowel + y > ys", run("two secret worlds here", "secret world", "mystery day", s), "two mystery days here");
        eq("plural es after x", run("secret worlds", "secret world", "big box", s), "big boxes");
        eq("plural es after s", run("secret worlds", "secret world", "big bus", s), "big buses");
        eq("plural es after ch / sh", run("secret worlds, secret worlds", "secret world", "church", s), "churches, churches");
        eq("plural es after sh", run("secret worlds", "secret world", "dish", s), "dishes");
        eq("found es: boxes > dogs", run("big boxes", "big box", "dog", s), "dogs");
        eq("possessive straight", run("the secret world's door", "secret world", "mystery land", s), "the mystery land's door");
        eq("possessive curly", run("the secret world\u2019s door", "secret world", "mystery land", s), "the mystery land\u2019s door");
        eq("plural possessive s'", run("the secret worlds' doors", "secret world", "mystery land", s), "the mystery lands' doors");
        eq("plural possessive s curly", run("the secret worlds\u2019 doors", "secret world", "mystery land", s), "the mystery lands\u2019 doors");
        eq("no ending = no change", run("a secret world.", "secret world", "mystery land", s), "a mystery land.");
        eq("not a longer word", run("secret worldly", "secret world", "mystery land", s), "secret worldly");
        eq("word mode: not inside a word with ending", run("xsecret worlds", "secret world", "mystery land", s), "xsecret worlds");
        eq("Bangla rep: ending copied as found", run("secret worlds", "secret world", "\u09B0\u09B9\u09B8\u09CD\u09AF", s), "\u09B0\u09B9\u09B8\u09CD\u09AFs");
        eq("rep ends with punctuation: ending as found", run("secret worlds", "secret world", "land.", s), "land.s");
        eq("Find ending with s: glasses", run("two glasses and a glass", "glass", "window", s), "two windows and a window");
        Opt sk = new Opt(); sk.mode = 1; sk.suffix = true; sk.keepCase = true;
        eq("keep case + plural: Secret Worlds", run("Secret Worlds", "secret world", "mystery land", sk), "Mystery Lands");
        eq("keep case + possessive: Secret World's", run("the Secret World's door", "secret world", "mystery land", sk), "the Mystery Land's door");
        eq("keep case + ALL CAPS plural", run("SECRET WORLDS", "secret world", "mystery box", sk), "MYSTERY BOXES");
        eq("keep case + ALL CAPS city", run("SECRET WORLDS", "secret world", "mystery city", sk), "MYSTERY CITIES");
        Opt sf = new Opt(); sf.mode = 1; sf.suffix = true; sf.flex = true; sf.keepCase = true;
        eq("flex + plural + keep: Secret-World's", run("the Secret-World's door", "secret world", "mystery land", sf), "the Mystery-Land's door");
        eq("flex + plural: secret_worlds", run("secret_worlds", "secret world", "mystery land", sf), "mystery_lands");
        Opt st = new Opt(); st.mode = 0; st.suffix = true;
        eq("text mode: suffix does nothing (the rest of the word stays)", run("secret worlds", "secret world", "mystery land", st), "mystery lands");   // 's stays outside the match
        Opt sl = new Opt(); sl.mode = 1; sl.suffix = true; sl.list = true;
        eq("list mode + plural", run("cats and dogs", "cat|dog", "pet", sl), "pets and pets");
        Opt sr = new Opt(); sr.mode = 2; sr.suffix = true;
        eq("regex mode: suffix does nothing", run("cats cat", "cat", "dog", sr), "dogs dog");
        Opt sp = new Opt(); sp.mode = 1; sp.suffix = true; sp.protect = new java.util.ArrayList<String>(); sp.protect.add("secret worlds");
        eq("protect + plural", run("secret worlds and secret world", "secret world", "mystery land", sp), "secret worlds and mystery land");
        Result r2 = ReplaceEngine.replaceAll("secret worlds, secret world's, secret world, secret worlds'", "secret world", "mystery land", s);
        t("plural: counts equal replacements", r2.count == 4 && r2.changed == 4 && r2.edits.size() == 4);
        eq("plural: edits give the same text", applyEdits("secret worlds, secret world's, secret world, secret worlds'", r2), r2.out);
        t("pluralOf: null for non ASCII / empty / punctuation", ReplaceEngine.pluralOf("") == null && ReplaceEngine.pluralOf("a.") == null && ReplaceEngine.pluralOf("\u09B0") == null);
        eq("pluralOf: boy / sky / fox", ReplaceEngine.pluralOf("boy") + "," + ReplaceEngine.pluralOf("sky") + "," + ReplaceEngine.pluralOf("fox"), "boys,skies,foxes");
        eq("withSuffix: possessive kept", ReplaceEngine.withSuffix("land", "'S"), "land'S");

        // ---- robustness: long white space run does not hang
        StringBuilder big = new StringBuilder("secret");
        for (int i = 0; i < 30000; i++) big.append(' ');
        big.append("world");
        long t0 = System.currentTimeMillis();
        Result rb = ReplaceEngine.replaceAll(big.toString(), "secret world", "mystery world", flex(0));
        t("30000 spaces run: fast and one hit", System.currentTimeMillis() - t0 < 1500 && rb.err == null && rb.count == 1);

        System.out.println("ReplaceFlexTest " + ok + "/" + (ok + bad) + (bad == 0 ? " ok" : " FAILED"));
        if (bad > 0) System.exit(1);
    }

    static Opt conf(int mode) { Opt o = new Opt(); o.mode = mode; return o; }

    /** Re-applies the edits list to the source: must equal the result text. */
    static String applyEdits(String src, Result r) {
        StringBuilder b = new StringBuilder(); int pos = 0;
        for (ReplaceEngine.Hit h : r.edits) { b.append(src, pos, h.start).append(h.repl); pos = h.end; }
        return b.append(src.substring(pos)).toString();
    }
}
