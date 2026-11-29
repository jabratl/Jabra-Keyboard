import com.mgb.keyboard.typing.ReplaceEngine;
import com.mgb.keyboard.typing.ReplaceEngine.Opt;
import com.mgb.keyboard.typing.ReplaceEngine.Result;

/** v0.74.0 (Step 4 of PLAN_SmartCase_Next): per hit control (as typed / skip). Pure Java engine test. */
public class ReplaceHitControlTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }
    static void eq(String n, String got, String want) { if (want.equals(got)) ok++; else { bad++; System.out.println("FAIL: " + n + "\n   got : [" + got + "]\n   want: [" + want + "]"); } }

    // the 4 sentences of the owner
    static final String S = "Secret world isn't ... the secret world, the Secret world, the SECRET WORLD";
    static Opt keep() { Opt o = new Opt(); o.keepCase = true; return o; }

    public static void main(String[] x) {
        Result base = ReplaceEngine.replaceAll(S, "secret world", "mystery world", keep());
        eq("baseline keep case", base.out, "Mystery world isn't ... the mystery world, the Mystery world, the MYSTERY WORLD");
        t("baseline: 4 hits, none marked", base.count == 4 && base.changed == 4 && base.skippedByUser == 0 && base.hits.get(0).mark == 0);

        // ---- as typed
        Opt o = keep(); o.setHitMode(3, 1);
        Result r = ReplaceEngine.replaceAll(S, "secret world", "Mystery World", o);
        eq("3rd as typed = Mystery World", r.out, "Mystery world isn't ... the mystery world, the Mystery World, the MYSTERY WORLD");
        t("3rd hit mark = 1, others 0", r.hits.get(2).mark == 1 && r.hits.get(0).mark == 0 && r.hits.get(1).mark == 0 && r.hits.get(3).mark == 0);
        Opt o2 = keep(); o2.setHitMode(2, 1);
        eq("2nd as typed (lower typed) = typed text, not case copied", ReplaceEngine.replaceAll("Secret world, secret world", "secret world", "Mystery World", o2).out, "Mystery world, Mystery World");

        // ---- skip
        Opt s = keep(); s.setHitMode(2, 2);
        Result rs = ReplaceEngine.replaceAll(S, "secret world", "mystery world", s);
        eq("skip the 2nd", rs.out, "Mystery world isn't ... the secret world, the Mystery world, the MYSTERY WORLD");
        t("skip counts: count 4, changed 3, skippedByUser 1", rs.count == 4 && rs.changed == 3 && rs.skippedByUser == 1 && rs.edits.size() == 3);
        t("skipped hit: mark 2 and repl == found", rs.hits.get(1).mark == 2 && rs.hits.get(1).repl.equals(rs.hits.get(1).found) && rs.hits.size() == 4);
        eq("edits give the same text", ReplaceFlexTest.applyEdits(S, rs), rs.out);
        t("info mentions the skipped one", ReplaceEngine.info(rs).contains("1 skipped by you") && ReplaceEngine.info(rs).startsWith("4 matches"));

        // ---- both, together with replaceNth / run
        Opt b = keep(); b.setHitMode(2, 2); b.setHitMode(3, 1);
        Result rb = ReplaceEngine.replaceAll(S, "secret world", "Mystery World", b);
        eq("skip 2 + as typed 3", rb.out, "Mystery world isn't ... the secret world, the Mystery World, the MYSTERY WORLD");
        Result rn = ReplaceEngine.replaceNth(S, "secret world", "mystery world", b, 2);
        t("replaceNth on a skipped hit: nothing changes, count stays 4", rn.out.equals(S) && rn.changed == 0 && rn.count == 4 && rn.skippedByUser == 1);
        Result rn3 = ReplaceEngine.replaceNth(S, "secret world", "Mystery World", b, 3);
        eq("replaceNth on the as typed hit (numbers stay stable)", rn3.out, "Secret world isn't ... the secret world, the Mystery World, the SECRET WORLD");
        Result rr = ReplaceEngine.run(S, "secret world", "Mystery World", b, 2, Integer.MAX_VALUE);
        eq("run from the 2nd on", rr.out, "Secret world isn't ... the secret world, the Mystery World, the MYSTERY WORLD");

        // ---- as typed switches the other features off for that hit
        Opt f = new Opt(); f.mode = 1; f.suffix = true; f.article = true; f.flex = true; f.setHitMode(1, 1);
        eq("as typed: no ending, no article, no separator copy", ReplaceEngine.replaceAll("an secret-worlds", "secret world", "mystery world", f).out, "an mystery world");
        Opt f2 = new Opt(); f2.mode = 1; f2.suffix = true; f2.article = true; f2.flex = true;
        eq("normal: all three work", ReplaceEngine.replaceAll("an secret-worlds", "secret world", "mystery world", f2).out, "a mystery-worlds");
        Opt f3 = new Opt(); f3.article = true; f3.setHitMode(1, 1);
        eq("as typed: article not adjusted", ReplaceEngine.replaceAll("an orange", "orange", "banana", f3).out, "an banana");

        // ---- regex mode
        Opt re = new Opt(); re.mode = 2; re.keepCase = true; re.setHitMode(1, 1);
        eq("regex + keep: as typed for hit 1", ReplaceEngine.replaceAll("Cat cat", "cat", "dog", re).out, "dog dog");
        Opt re2 = new Opt(); re2.mode = 2; re2.setHitMode(2, 2);
        eq("regex: skip", ReplaceEngine.replaceAll("cat cat cat", "cat", "dog", re2).out, "dog cat dog");

        // ---- out of range, no effect
        Opt oor = keep(); oor.setHitMode(0, 2); oor.setHitMode(-5, 2); oor.setHitMode(99, 2); oor.setHitMode(ReplaceEngine.MAX_MATCHES + 1, 1);
        t("indexes out of range are ignored", oor.skip.cardinality() == 1 && oor.skip.get(99) && oor.asTyped.isEmpty());
        eq("a mark beyond the number of hits changes nothing", ReplaceEngine.replaceAll(S, "secret world", "mystery world", oor).out, base.out);
        t("hitMode reads back", oor.hitMode(99) == 2 && oor.hitMode(1) == 0 && oor.hitMode(0) == 0 && oor.hitMode(-1) == 0);
        Opt sw = keep(); sw.setHitMode(2, 2); sw.setHitMode(2, 1);
        t("setHitMode replaces the old choice (skip > as typed)", sw.hitMode(2) == 1 && !sw.skip.get(2));
        sw.setHitMode(2, 0);
        t("normal clears", sw.hitMode(2) == 0 && sw.asTyped.isEmpty() && sw.skip.isEmpty());

        // ---- copy independence, clear, pack
        Opt c = keep(); c.setHitMode(1, 2); c.setHitMode(2, 1);
        Opt cc = c.copy();
        t("copy has the same marks", cc.hitMode(1) == 2 && cc.hitMode(2) == 1);
        cc.setHitMode(1, 0); c.setHitMode(3, 2);
        t("copy is independent (both ways)", c.hitMode(1) == 2 && cc.hitMode(3) == 0);
        c.clearHits();
        t("clearHits", c.skip.isEmpty() && c.asTyped.isEmpty() && cc.hitMode(2) == 1);
        Opt pk = keep(); pk.setHitMode(1, 2);
        t("marks are NOT packed", ReplaceEngine.pack(pk) == ReplaceEngine.pack(keep()) && ReplaceEngine.unpack(ReplaceEngine.pack(pk)).skip.isEmpty());

        // ---- protect list: numbers count only non-protected matches (same as the preview)
        Opt pr = keep(); pr.protect = new java.util.ArrayList<String>(); pr.protect.add("... the secret"); pr.setHitMode(2, 2);
        Result rp = ReplaceEngine.replaceAll(S, "secret world", "mystery world", pr);
        t("protect + skip: protected not counted, number 2 = the 3rd text hit", rp.skipped == 1 && rp.count == 3 && rp.skippedByUser == 1 && rp.out.equals("Mystery world isn't ... the secret world, the Secret world, the MYSTERY WORLD"));

        // ---- sets / pair lists never use the marks or the new options
        java.util.List<com.mgb.keyboard.typing.ReplaceRules.Rule> rules = com.mgb.keyboard.typing.ReplaceRules.parse("secret world => mystery world").rules;
        Opt so = new Opt(); so.setHitMode(1, 2); so.flex = true; so.suffix = true; so.article = true;
        com.mgb.keyboard.typing.ReplaceRules.RunResult rr2 = com.mgb.keyboard.typing.ReplaceRules.run("an secret-world, secret world", rules, so);
        eq("a set ignores marks, Flex, Plural and Article", rr2.out, "an secret-world, mystery world");

        // ---- time / memory: many hits with marks
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 5000; i++) big.append("cat ");
        Opt bo = new Opt();
        for (int i = 1; i <= 5000; i += 2) bo.setHitMode(i, 2);
        Result rbig = ReplaceEngine.replaceAll(big.toString(), "cat", "dog", bo);
        t("5000 hits, half skipped", rbig.err == null && rbig.count == 5000 && rbig.changed == 2500 && rbig.skippedByUser == 2500 && rbig.hits.size() == ReplaceEngine.MAX_HITS);

        System.out.println("ReplaceHitControlTest " + ok + "/" + (ok + bad) + (bad == 0 ? " ok" : " FAILED"));
        if (bad > 0) System.exit(1);
    }
}
