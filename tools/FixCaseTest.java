import com.mgb.keyboard.typing.ReplaceEngine;
import com.mgb.keyboard.typing.ReplaceEngine.Opt;
import com.mgb.keyboard.typing.ReplaceRules;

/** v0.77.0: Keep case in NAMES mode (Project Fix / Fix names / smart: rules) uses the word-by-word smart case, proper names typed with a capital are protected. */
public class FixCaseTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }
    static void eq(String n, String got, String want) { if (want.equals(got)) ok++; else { bad++; System.out.println("FAIL: " + n + "\n   got : [" + got + "]\n   want: [" + want + "]"); } }
    static String kp(String f, String r) { return ReplaceEngine.keepCaseProject(f, r); }

    public static void main(String[] x) {
        // ---- proper names typed with a capital stay
        eq("lower found + proper rep: as typed", kp("ramu", "Rahul"), "Rahul");
        eq("Title found", kp("Ramu", "Rahul"), "Rahul");
        eq("ALL CAPS found = whole rep in capitals", kp("RAMU", "Rahul"), "RAHUL");
        eq("lower found, 3 words: proper words stay", kp("nine provinces divine land", "Jiuzhou Divine Land"), "Jiuzhou Divine Land");
        eq("Title found, same", kp("Nine Provinces Divine Land", "Jiuzhou Divine Land"), "Jiuzhou Divine Land");
        eq("ALL CAPS found, 3 words", kp("NINE PROVINCES DIVINE LAND", "Jiuzhou Divine Land"), "JIUZHOU DIVINE LAND");
        eq("Xiao yan + Xiao Yan: Yan is a name, stays", kp("Xiao yan", "Xiao Yan"), "Xiao Yan");
        eq("the NORMAL keep case would lower it (contrast)", ReplaceEngine.keepCase("Xiao yan", "Xiao Yan"), "Xiao yan");
        // ---- words typed in lower case follow the found look (new: word by word)
        eq("Secret world + mystery world > Mystery world", kp("Secret world", "mystery world"), "Mystery world");
        eq("old names rule gave it as typed (contrast)", ReplaceEngine.keepCaseNames("Secret world", "mystery world"), "mystery world");
        eq("lower found + lower rep stays lower", kp("secret world", "mystery world"), "mystery world");
        eq("Title found + lower rep > Title", kp("Secret World", "mystery world"), "Mystery World");
        eq("ALL CAPS found + lower rep", kp("SECRET WORLD", "mystery world"), "MYSTERY WORLD");
        eq("mix typed: lower word follows, Capital word stays", kp("secret Base", "grand Hall"), "grand Hall");
        eq("mix typed 2", kp("Secret base", "grand Hall"), "Grand Hall");
        // ---- small words
        eq("typed capital Of is a name part: stays", kp("Old Hall Inn", "Hall Of Fame"), "Hall Of Fame");
        eq("typed lower of: title keeps it small", kp("Old Hall Inn", "hall of fame"), "Hall of Fame");
        // ---- no case / safe
        eq("Bangla found: as typed", kp("\u09B0\u09BE\u09AE\u09C1", "Rahul"), "Rahul");
        eq("null / empty safe", String.valueOf(kp(null, "a")) + "|" + kp("A", "") + "|" + String.valueOf(kp("A", null)), "a||null");
        eq("acronym typed stays", kp("secret base", "NASA base"), "NASA base");

        // ---- through the engine (names mode = Opt.smart)
        Opt o = new Opt(); o.smart = true; o.keepCase = true; o.mode = ReplaceEngine.MODE_WORD;
        eq("engine: three looks", ReplaceEngine.replaceAll("the XIAO YAN door, Xiao-Yan, xiao yan, Xiao yan", "Xiao Yan", "Lin Fen", o).out, "the LIN FEN door, Lin Fen, Lin Fen, Lin Fen");
        eq("engine: Secret world sentence", ReplaceEngine.replaceAll("Secret world is here", "secret world", "mystery world", o).out, "Mystery world is here");
        eq("engine: Rahul stays Rahul", ReplaceEngine.replaceAll("ramu and Ramu and RAMU", "ramu", "Rahul", o).out, "Rahul and Rahul and RAHUL");
        Opt n = new Opt(); n.smart = true; n.keepCase = false;
        eq("engine: keep OFF = as typed", ReplaceEngine.replaceAll("ramu RAMU", "ramu", "Rahul", n).out, "Rahul Rahul");

        // ---- through a rule (keep: smart:), the Fix path
        java.util.List<ReplaceRules.Rule> rules = ReplaceRules.parse("keep: smart: nine provinces divine land => Jiuzhou Divine Land").rules;
        ReplaceRules.RunResult r = ReplaceRules.run("Nine Provinces Divine Land, nine provinces divine land, NINE PROVINCES DIVINE LAND", rules, new Opt());
        eq("rule keep: smart:", r.out, "Jiuzhou Divine Land, Jiuzhou Divine Land, JIUZHOU DIVINE LAND");
        java.util.List<ReplaceRules.Rule> r2 = ReplaceRules.parse("keep: smart: secret world => mystery world").rules;
        eq("rule: Secret world > Mystery world", ReplaceRules.run("Secret world", r2, new Opt()).out, "Mystery world");

        // ---- plain keep case unchanged by this version
        Opt p = new Opt(); p.keepCase = true;
        eq("plain keep case: not changed", ReplaceEngine.replaceAll("Xiao yan", "xiao yan", "Xiao Yan", p).out, "Xiao yan");

        System.out.println("FixCaseTest " + ok + "/" + (ok + bad) + (bad == 0 ? " ok" : " FAILED"));
        if (bad > 0) System.exit(1);
    }
}
