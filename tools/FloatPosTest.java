import com.mgb.keyboard.typing.FloatPos;

/** v0.75.0 (Part 2: P7): first place of the floating window. Pure Java. */
public class FloatPosTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }

    public static void main(String[] x) {
        t("portrait suffix empty (old pref names)", FloatPos.suffix(1080, 2400).isEmpty());
        t("landscape suffix", FloatPos.suffix(2400, 1080).equals("_l"));
        t("square = portrait", FloatPos.suffix(1000, 1000).isEmpty());
        // phone 1080 x 2400, keyboard top 1500, window 800 x 400
        int[] p = FloatPos.firstPlace(140, 800, 400, 1500, -1, -1, 0, 0, 1080, 2400, 16, 12);
        t("no cursor info = just above the keyboard", p[0] == 140 && p[1] == 1500 - 400 - 16);
        // the cursor line is at 1200..1260: the old place (1084..1484) would cover it
        int[] q = FloatPos.firstPlace(140, 800, 400, 1500, 1200, 1260, 0, 0, 1080, 2400, 16, 12);
        t("covers the line > goes above the line", q[1] == 1200 - 400 - 16 && !FloatPos.overlaps(q[1], 400, 1200, 1260));
        // cursor line near the top: no room above, room between line and keyboard is too small -> old place
        int[] r = FloatPos.firstPlace(140, 800, 400, 1500, 200, 260, 0, 0, 1080, 2400, 16, 12);
        t("cursor far above the window = old place", r[1] == 1500 - 400 - 16);
        // cursor line high up and the window would cover it only when the keyboard is low
        int[] s = FloatPos.firstPlace(140, 800, 700, 1000, 300, 360, 0, 0, 1080, 2400, 16, 12);   // old y = 284..984 covers 300..360, above = -416
        t("covered but no room above = old place", s[1] == 1000 - 700 - 16);
        int[] u = FloatPos.firstPlace(140, 800, 500, 900, 200, 260, 0, 0, 1080, 2400, 16, 12);   // old y = 384 .. 884, cursor 200..260 not covered
        t("not covered = old place", u[1] == 900 - 500 - 16);
        // covered, no room above (top 12), below the line fits: line 100..160, window 300 high, keyboard 520: old y = 204..504 (no overlap) -> use a lower line
        int[] v = FloatPos.firstPlace(140, 800, 300, 520, 150, 210, 0, 0, 1080, 2400, 16, 12);   // old y = 204..504 overlaps 150..210; above = -166 < 12; below = 226, 226+300 > 519 -> old
        t("nothing fits = old place", v[1] == 204);
        int[] w = FloatPos.firstPlace(140, 800, 200, 700, 250, 310, 0, 0, 1080, 2400, 16, 12);   // old y = 484..684 no overlap
        t("no overlap", w[1] == 484);
        int[] k = FloatPos.firstPlace(140, 800, 300, 700, 400, 460, 0, 0, 1080, 2400, 16, 12);   // old 384..684 covers 400..460, above = 84
        t("covered, room above the line", k[1] == 84 && !FloatPos.overlaps(k[1], 300, 400, 460));
        // clamp: x outside
        int[] c = FloatPos.firstPlace(5000, 800, 400, 1500, -1, -1, 0, 0, 1080, 2400, 16, 12);
        t("x clamped inside the screen", c[0] == 1080 - 12 - 800);
        int[] d = FloatPos.firstPlace(-50, 800, 400, 1500, -1, -1, 0, 0, 1080, 2400, 16, 12);
        t("x clamped left", d[0] == 12);
        t("overlaps unknown cursor", !FloatPos.overlaps(100, 400, -1, -1) && !FloatPos.overlaps(100, 400, 50, 50));
        t("overlaps edges touch = no", !FloatPos.overlaps(100, 100, 200, 260) && !FloatPos.overlaps(300, 100, 200, 300));
        System.out.println("FloatPosTest " + ok + "/" + (ok + bad) + " ok");
        if (bad > 0) System.exit(1);
    }
}
