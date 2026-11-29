import com.mgb.keyboard.typing.ReplaceEngine;
import com.mgb.keyboard.typing.ReplaceEngine.Opt;

/**
 * v0.70.0 smart case v2 tests + v0.71.0 title case small words (computer only).
 * javac -encoding UTF-8 -d out app/src/main/java/com/mgb/keyboard/typing/*.java tools/SmartCaseTest.java && java -cp out SmartCaseTest
 */
public class SmartCaseTest {
    static int ok = 0, bad = 0;
    static void eq(String n, String got, String want) { if (want.equals(got)) ok++; else { bad++; System.out.println("FAIL: " + n + "  got [" + got + "]  want [" + want + "]"); } }
    static String run(String text, String find, String with, boolean smart) {
        Opt o = new Opt(); o.keepCase = true; o.smart = smart;
        return ReplaceEngine.replaceAll(text, find, with, o).out;
    }
    public static void main(String[] a) {
        String text = "1. Secret World isn't what you thought of.\n2. We will move to the secret world.\n3. It was the Secret world.\n4. He was the boss in the SECRET WORLD.";
        String want = "1. Mystery World isn't what you thought of.\n2. We will move to the mystery world.\n3. It was the Mystery world.\n4. He was the boss in the MYSTERY WORLD.";
        eq("owner example, typed Title", run(text, "secret world", "Mystery World", false), want);
        eq("owner example, typed lower", run(text, "secret world", "mystery world", false), want);
        eq("owner example, Find typed Title", run(text, "Secret World", "Mystery World", false), want);
        eq("sentence look", ReplaceEngine.keepCase("Secret world", "Mystery World"), "Mystery world");
        eq("one found word, two rep words lower", ReplaceEngine.keepCase("secret", "Mystery World"), "mystery world");
        eq("one found word capital, two rep words", ReplaceEngine.keepCase("Secret", "mystery world"), "Mystery World");
        eq("found caps single word", ReplaceEngine.keepCase("SECRET", "mystery world"), "MYSTERY WORLD");
        eq("mixed positional", ReplaceEngine.keepCase("Secret WORLD", "mystery land"), "Mystery LAND");
        eq("extra rep words copy last (sentence)", ReplaceEngine.keepCase("Secret world", "Mystery Land Fire"), "Mystery land fire");
        eq("extra rep words copy last (title)", ReplaceEngine.keepCase("Secret World", "mystery land fire"), "Mystery Land Fire");
        eq("hyphen found", ReplaceEngine.keepCase("Secret-World", "mystery world"), "Mystery World");
        eq("fixed acronym stays", ReplaceEngine.keepCase("secret base", "NASA Base"), "NASA base");
        eq("fixed iPhone stays", ReplaceEngine.keepCase("secret phone", "iPhone Case"), "iPhone case");
        eq("pronoun I stays", ReplaceEngine.keepCase("secret story", "I Story"), "I story");
        eq("rep typed in caps stays", ReplaceEngine.keepCase("secret", "NASA"), "NASA");
        eq("rep typed in caps, found caps", ReplaceEngine.keepCase("SECRET", "nasa"), "NASA");
        eq("mixed found: rep as typed", ReplaceEngine.keepCase("hELLo", "world"), "world");
        eq("no case found (Bangla) as typed", ReplaceEngine.keepCase("\u0986\u09AE\u09BF", "Mystery"), "Mystery");
        eq("single capital letter", ReplaceEngine.keepCase("A", "x"), "X");
        eq("two single capitals = caps", ReplaceEngine.keepCase("A B", "xy"), "XY");
        eq("null safe", ReplaceEngine.keepCase(null, "x"), "x");
        eq("empty rep", ReplaceEngine.keepCase("A", ""), "");
        eq("Russian caps", ReplaceEngine.keepCase("\u041F\u0420\u0418\u0412\u0415\u0422", "\u0434\u0430"), "\u0414\u0410");
        eq("Russian title", ReplaceEngine.keepCase("\u041F\u0440\u0438\u0432\u0435\u0442", "\u0434\u0430"), "\u0414\u0430");
        // names mode (Fix names): a proper noun is never made lower-case
        eq("names mode keeps Rahul", run("ramu came", "ramu", "Rahul", true), "Rahul came");
        eq("names mode caps", run("RAMU came", "ramu", "Rahul", true), "RAHUL came");
        eq("names mode title", run("Ramu came", "ramu", "rahul", true), "Rahul came");
        // apostrophe / possessive: only the found words are used
        eq("possessive text", run("the Secret World's door", "secret world", "mystery world", false), "the Mystery World's door");
        // v0.71.0 title case: small words stay small (not first, not last)
        eq("title: extension small word", ReplaceEngine.keepCase("Secret World", "mystery land of fire"), "Mystery Land of Fire");
        eq("title: typed Title, same result", ReplaceEngine.keepCase("Secret World", "Mystery Land Of Fire"), "Mystery Land of Fire");
        eq("title: one found word, extension", ReplaceEngine.keepCase("Secret", "land of fire"), "Land of Fire");
        eq("title: small word inside found length", ReplaceEngine.keepCase("Secret World", "land of fire"), "Land of Fire");
        eq("title: the / and / in", ReplaceEngine.keepCase("Secret World", "king and the queen in red"), "King and the Queen in Red");
        eq("title: first word The stays capital", ReplaceEngine.keepCase("Secret World", "the land of fire"), "The Land of Fire");
        eq("title: last word stays capital", ReplaceEngine.keepCase("Secret World", "land of"), "Land Of");
        eq("title: found has the small word capital at same place", ReplaceEngine.keepCase("Lord Of Rings", "king of fire"), "King Of Fire");
        eq("title: found has small word lower = not all title", ReplaceEngine.keepCase("Lord of Rings", "king of fire"), "King of Fire");
        eq("title: colon starts a part", ReplaceEngine.keepCase("Secret World", "land: the end of all"), "Land: The End of All");
        eq("title: dash starts a part", ReplaceEngine.keepCase("Secret World", "land \u2014 the end of all"), "Land \u2014 The End of All");
        eq("title: ALL CAPS found unchanged", ReplaceEngine.keepCase("SECRET WORLD", "mystery land of fire"), "MYSTERY LAND OF FIRE");
        eq("title: U look word not lowered", ReplaceEngine.keepCase("Secret WORLD", "mystery land of fire"), "Mystery LAND OF FIRE");
        eq("title: sentence look unchanged", ReplaceEngine.keepCase("Secret world", "Mystery Land Of Fire"), "Mystery land of fire");
        eq("title: lower found unchanged", ReplaceEngine.keepCase("secret world", "Mystery Land Of Fire"), "mystery land of fire");
        eq("title: iPhone fixed word stays", ReplaceEngine.keepCase("Secret World", "iPhone of Fire"), "iPhone of Fire");
        eq("title: Bangla found as typed", ReplaceEngine.keepCase("\u0986\u09AE\u09BF", "Land Of Fire"), "Land Of Fire");
        eq("title: names mode unchanged", run("Ramu came", "ramu", "king Of rahul", true), "King Of Rahul came");
        eq("title: end to end", run("It is the Secret World today.", "secret world", "mystery land of fire", false), "It is the Mystery Land of Fire today.");
        System.out.println("SmartCaseTest: " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
