import com.mgb.keyboard.typing.ReplaceEngine;
import com.mgb.keyboard.typing.ReplaceEngine.Opt;
import com.mgb.keyboard.typing.ReplaceEngine.Result;

/** v0.73.0 (Step 3 of PLAN_SmartCase_Next): a / an adjust. Pure Java engine test. */
public class ReplaceArticleTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }
    static void eq(String n, String got, String want) { if (want.equals(got)) ok++; else { bad++; System.out.println("FAIL: " + n + "\n   got : [" + got + "]\n   want: [" + want + "]"); } }
    static Opt art() { Opt o = new Opt(); o.article = true; return o; }
    static String run(String text, String find, String with, Opt o) { return ReplaceEngine.replaceAll(text, find, with, o).out; }

    public static void main(String[] x) {
        t("article default OFF, pack 0", !new Opt().article && ReplaceEngine.pack(new Opt()) == 0);
        eq("OFF: text outside the match is never touched", run("an orange", "orange", "banana", new Opt()), "an banana");

        // ---- the two main directions
        eq("an > a", run("I ate an orange today", "orange", "banana", art()), "I ate a banana today");
        eq("a > an", run("a house", "house", "hour", art()), "an hour");
        eq("A > An", run("A house is here", "house", "hour", art()), "An hour is here");
        eq("An > A", run("An orange is here", "orange", "banana", art()), "A banana is here");
        eq("same article: nothing extended", run("an orange", "orange", "apple", art()), "an apple");
        eq("same article: hit found stays the match only", ReplaceEngine.replaceAll("an orange", "orange", "apple", art()).hits.get(0).found, "orange");
        Result r = ReplaceEngine.replaceAll("an orange", "orange", "banana", art());
        t("changed article: found = article + match", r.hits.get(0).found.equals("an orange") && r.hits.get(0).repl.equals("a banana") && r.hits.get(0).start == 0 && r.hits.get(0).end == 9);

        // ---- vowel sound
        eq("hour", run("a day", "day", "hour", art()), "an hour");
        eq("honest", run("a thing", "thing", "honest man", art()), "an honest man");
        eq("honor / honour", run("a day a day", "day", "honour", art()), "an honour an honour");
        eq("heir", run("a day", "day", "heir", art()), "an heir");
        eq("university", run("an apple", "apple", "university", art()), "a university");
        eq("umbrella", run("a thing", "thing", "umbrella", art()), "an umbrella");
        eq("European", run("an apple", "apple", "European", art()), "a European");
        eq("one", run("an apple", "apple", "one", art()), "a one");
        eq("once", run("an apple", "apple", "once-popular idea", art()), "a once-popular idea");
        eq("unusual / unimportant / uninterested", run("a x, a x, a x", "x", "unusual", art()), "an unusual, an unusual, an unusual");
        eq("unimportant", run("a x", "x", "unimportant", art()), "an unimportant");
        eq("uninterested", run("a x", "x", "uninterested", art()), "an uninterested");
        eq("unicorn", run("an item, an item", "item", "unicorn", art()), "a unicorn, a unicorn");
        eq("unique", run("an apple", "apple", "unique plan", art()), "a unique plan");
        eq("user", run("an apple", "apple", "user", art()), "a user");
        eq("urban", run("a city", "city", "urban area", art()), "an urban area");
        eq("hat > hotel (h is not silent)", run("an hour", "hour", "hotel", art()), "a hotel");
        eq("eight", run("a nine", "nine", "eight", art()), "an eight");
        eq("x-ray by letter name", run("a scan", "scan", "X-ray", art()), "an X-ray");
        eq("T-shirt", run("an item", "item", "T-shirt", art()), "a T-shirt");
        eq("U-turn", run("an item", "item", "U-turn", art()), "a U-turn");
        eq("e-mail", run("a note", "note", "e-mail", art()), "an e-mail");
        eq("acronym is not guessed", run("an apple", "apple", "NASA base", art()), "an NASA base");
        eq("digit: not guessed", run("an apple", "apple", "8-ball", art()), "an 8-ball");
        eq("Bangla rep: not touched", run("an apple", "apple", "\u0986\u09AE", art()), "an \u0986\u09AE");
        eq("rep starts with a quote: not touched", run("an apple", "apple", "\"banana\"", art()), "an \"banana\"");
        eq("empty rep: not touched", run("an apple", "apple", "", art()), "an ");

        // ---- not an article
        eq("and", run("this and orange", "orange", "banana", art()), "this and banana");
        eq("than", run("better than orange", "orange", "banana", art()), "better than banana");
        eq("a at text start IS an article", run("a house", "house", "orange", art()), "an orange");
        eq("a at text start, 2nd word match", run("a house", "house", "banana", art()), "a banana");
        eq("part of a word (pa)", run("pa orange", "orange", "banana", art()), "pa banana");
        eq("digit before a", run("2a orange", "orange", "banana", art()), "2a banana");
        eq("two spaces: no extend", run("an  orange", "orange", "banana", art()), "an  banana");
        eq("new line: no extend", run("an\norange", "orange", "banana", art()), "an\nbanana");
        eq("tab: no extend", run("an\torange", "orange", "banana", art()), "an\tbanana");
        eq("article after a hyphen is a word", run("x-a house", "house", "orange", art()), "x-an orange");
        eq("a with no space: no extend", run("anorange", "orange", "banana", art()), "anbanana");

        // ---- keep case together
        Opt k = art(); k.keepCase = true;
        eq("AN ORANGE + banana > A BANANA", run("AN ORANGE", "orange", "banana", k), "A BANANA");
        eq("A HOUSE + hour > AN HOUR", run("A HOUSE", "house", "hour", k), "AN HOUR");
        eq("An Orange + banana > A Banana", run("An Orange", "orange", "banana", k), "A Banana");
        eq("an orange (lower) + Banana > a banana", run("an orange", "orange", "Banana", k), "a banana");
        eq("An orange + banana > A banana", run("An orange", "orange", "banana", k), "A banana");
        eq("keep case, no article word: unchanged behaviour", run("the Orange", "orange", "banana", k), "the Banana");
        eq("same article after keep case: only the match changes", run("An old world", "old world", "hour glass", k), "An hour glass");

        // ---- several hits, previous match overlap
        eq("many hits", run("an orange, a apple, an orange", "orange", "banana", art()), "a banana, a apple, a banana");
        eq("many hits with find apple", run("a apple and an apple", "apple", "banana", art()), "a banana and a banana");
        eq("match right after match (no overlap)", run("a x a x", "x", "orange", art()), "an orange an orange");

        // ---- word mode / list / regex / smart
        Opt w = art(); w.mode = 1;
        eq("word mode", run("an orange and oranges", "orange", "banana", w), "a banana and oranges");
        Opt l = art(); l.list = true;
        eq("list mode", run("an orange and a pear", "orange|pear", "plum", l), "a plum and a plum");
        Opt re = art(); re.mode = 2;
        eq("regex mode: not used", run("an orange", "orange", "banana", re), "an banana");
        Opt sm = art(); sm.smart = true;
        eq("names mode: not used", run("an orange", "orange", "banana", sm), "an banana");

        // ---- protect
        Opt p = art(); p.protect = new java.util.ArrayList<String>(); p.protect.add("an orange");
        Result rp = ReplaceEngine.replaceAll("an orange and an orange", "orange", "banana", p);
        t("protected match skipped (it overlaps the protected text)", rp.skipped == 2 && rp.changed == 0);
        Opt p2 = art(); p2.protect = new java.util.ArrayList<String>(); p2.protect.add("eat an");
        eq("protect that touches the article: no extend", run("eat an orange", "orange", "banana", p2), "eat an banana");

        // ---- counts / edits
        String src = "an orange, A orange, an orange, the orange";
        Result rc = ReplaceEngine.replaceAll(src, "orange", "banana", art());
        t("counts", rc.count == 4 && rc.changed == 4 && rc.edits.size() == 4);
        eq("edits give the same text", ReplaceFlexTest.applyEdits(src, rc), rc.out);
        eq("result", rc.out, "a banana, A banana, a banana, the banana");
        Result rn = ReplaceEngine.replaceNth(src, "orange", "banana", art(), 2);
        eq("replaceNth only the 2nd (article too)", rn.out, "an orange, A banana, an orange, the orange");
        t("replaceNth: one edit, same article = only the match (start 13)", rn.edits.size() == 1 && rn.edits.get(0).start == 13 && rn.edits.get(0).found.equals("orange"));

        // ---- articleFor unit
        eq("articleFor a > an", ReplaceEngine.articleFor("orange", "a"), "an");
        eq("articleFor AN > A", ReplaceEngine.articleFor("banana", "AN"), "A");
        eq("articleFor shout", ReplaceEngine.articleFor("hour", "A", true), "AN");
        t("articleFor null / empty", ReplaceEngine.articleFor(null, "a") == null && ReplaceEngine.articleFor("", "a") == null && ReplaceEngine.articleFor("x", "") == null);

        System.out.println("ReplaceArticleTest " + ok + "/" + (ok + bad) + (bad == 0 ? " ok" : " FAILED"));
        if (bad > 0) System.exit(1);
    }
}
