import java.io.*;
import java.nio.charset.StandardCharsets;

/** v0.58.7: guard. "Add novel" must NOT use an AlertDialog (a keyboard has no window token: the dialog never opened and the novel was not created).
 *  The name is typed with the panel's own small keys (typing == 13). Reads the REAL Kotlin sources (run from the repo root). */
public class NovelNameTypingTest {
    static int total = 0, fail = 0;
    static void ok(boolean c, String m) { total++; if (!c) { fail++; System.out.println("FAIL: " + m); } }
    static String read(String p) throws IOException {
        File f = new File(p);
        ok(f.isFile(), p + " found (run from the repo root)");
        if (!f.isFile()) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String l; while ((l = r.readLine()) != null) sb.append(l).append('\n');
        }
        return sb.toString();
    }
    static boolean has(String s, String t) { return s.indexOf(t) >= 0; }

    public static void main(String[] a) throws Exception {
        String rp = read("app/src/main/java/com/mgb/keyboard/ReplacePanel.kt");
        String fv = read("app/src/main/java/com/mgb/keyboard/ProjectView.kt");

        ok(!has(rp, "setTitle(\"Add novel\")"), "ReplacePanel: no AlertDialog titled Add novel");
        ok(!has(fv, "setTitle(\"Add novel\")"), "ProjectView: no AlertDialog titled Add novel");
        ok(has(fv, "api.type(13)"), "ProjectView: + Add novel opens the typing box (api.type(13))");

        ok(has(rp, "private var novelNameBuf"), "ReplacePanel: novelNameBuf field");
        ok(has(rp, "else if (typing == 13) novelNameBuf else repl"), "cur() knows typing 13");
        ok(has(rp, "else if (typing == 13) novelNameBuf = v else repl = v"), "setCur() knows typing 13");
        ok(has(rp, "else if (typing == 13) \"Project: \""), "showValue() label for typing 13");
        ok(has(rp, "13 -> \"Add project\"") && has(rp, "13 -> commitNovelName()"), "main keyboard card has the Add project button (v0.84.0)");
        ok(has(rp, "fun commitNovelName()"), "commitNovelName exists");
        ok(has(rp, "val r = fnAddNovel(novelNameBuf)"), "commit uses the tested fnAddNovel (NovelBook.add + verified save)");
        ok(has(rp, "typing = if (fnBack) 10 else 0;"), "Done leaves the name / keep box back to Fix terms (v0.60.0: no old Novels list any more)");
        ok(has(rp, "pasteBack = typing") && has(rp, "startMainKb(pasteBack, true)"), "paste picker returns to the name box (main keyboard)");
        ok(!has(rp, "private fun typeView(") && !has(rp, "private fun fillKeys(") && !has(rp, "private fun openPicker("), "v0.84.0: the small keyboard (typeView / fillKeys / openPicker) does not exist any more");
        ok(has(rp, "card.onCaret = { off -> mkTapCaret(off) }") && has(rp, "private fun mkTapCaret("), "v0.84.0: touch on the typed line moves the cursor");
        ok(has(rp, "private fun floatFailed(reason: String)") && has(rp, "if (anchor.windowToken == null) return") && has(rp, "if (mkOn) true else ("), "v0.84.1: a float failure while the main keyboard types never redraws the panel / switches the card off");
        ok(has(rp, "if (which == 13) novelNameBuf = \"\""), "api.type(13) starts with an empty name");
        ok(!has(rp, "fun showNovelNameDialog()") && !has(rp, "fun novelsView()"), "v0.60.0: the old Novels screen and its dialog starter are gone");
        ok(has(rp, "else if (typing == 14) fnKeepIn else if (typing == 15) fnPairIn else if (typing == 13) novelNameBuf else repl"), "cur() also knows typing 14 (Keep as is box)");

        System.out.println("NovelNameTypingTest " + (total - fail) + "/" + total + (fail == 0 ? " OK" : " FAILED"));
        if (fail > 0) System.exit(1);
    }
}
