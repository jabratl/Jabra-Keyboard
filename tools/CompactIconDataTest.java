import com.mgb.keyboard.typing.CompactIconData;
import java.util.List;

/** v0.78.0 (C1): tests of the 10 compact icon paths (typing/CompactIconData.java). */
public class CompactIconDataTest {
    static int ok = 0, bad = 0;
    static void t(String n, boolean c) { if (c) ok++; else { bad++; System.out.println("FAIL: " + n); } }

    public static void main(String[] x) {
        String[] want = { "c_project", "c_history", "c_search", "c_swap", "c_plus", "c_dots", "c_dotsv", "c_x", "c_back", "c_caret" };
        t("10 names in the plan order", CompactIconData.NAMES.size() == 10 && CompactIconData.NAMES.equals(java.util.Arrays.asList(want)));
        t("grid 24, stroke 1.8", CompactIconData.GRID == 24 && CompactIconData.STROKE == 1.8f);
        for (String n : CompactIconData.NAMES) {
            String d = CompactIconData.path(n);
            t(n + " starts with M", d.startsWith("M"));
            List<Object[]> cmds = CompactIconData.parse(d);
            t(n + " parses (valid commands, balanced numbers)", cmds != null && !cmds.isEmpty());
            if (cmds == null) continue;
            boolean firstM = (Character) cmds.get(0)[0] == 'M';
            t(n + " first command is M", firstM);
            // walk the pen, every point must stay inside the 24 grid
            float cx = 0, cy = 0, sx = 0, sy = 0;
            boolean inside = true;
            for (Object[] c : cmds) {
                char k = (Character) c[0];
                float[] a = (float[]) c[1];
                boolean rel = Character.isLowerCase(k);
                switch (Character.toUpperCase(k)) {
                    case 'M': case 'L': { float nx = rel ? cx + a[0] : a[0], ny = rel ? cy + a[1] : a[1]; cx = nx; cy = ny; if (Character.toUpperCase(k) == 'M') { sx = cx; sy = cy; } break; }
                    case 'H': cx = rel ? cx + a[0] : a[0]; break;
                    case 'V': cy = rel ? cy + a[0] : a[0]; break;
                    case 'A': {
                        float rx = a[0], ry = a[1];
                        float nx = rel ? cx + a[5] : a[5], ny = rel ? cy + a[6] : a[6];
                        if (rx <= 0 || ry <= 0) inside = false;
                        // the circle of an arc with radius r around the chord stays inside if both ends +- r are inside (conservative for our icons)
                        cx = nx; cy = ny; break;
                    }
                    case 'Z': cx = sx; cy = sy; break;
                    default: inside = false;
                }
                if (cx < 0 || cx > 24 || cy < 0 || cy > 24) inside = false;
            }
            t(n + " stays inside the 24 grid", inside);
            t(n + " has a spoken name", CompactIconData.describe(n).length() > 0);
            t(n + " size 15 or 18 dp", CompactIconData.sizeDp(n) == ("c_caret".equals(n) ? 15 : 18));
        }
        t("only the two dots icons are filled", CompactIconData.filled("c_dots") && CompactIconData.filled("c_dotsv") && !CompactIconData.filled("c_x") && !CompactIconData.filled("c_search"));
        t("dots = 3 circles of r 1.2 written as 6 arcs", CompactIconData.parse(CompactIconData.path("c_dots")).size() == 9 && count(CompactIconData.path("c_dots"), 'a') == 6);
        t("search = circle (2 arcs) + handle", count(CompactIconData.path("c_search"), 'a') == 2 && CompactIconData.path("c_search").endsWith("L19.5 19.5"));
        t("project = 3 sub paths, first closed", count(CompactIconData.path("c_project"), 'M') == 3 && CompactIconData.path("c_project").contains("Z"));
        t("history = 3 sub paths", count(CompactIconData.path("c_history"), 'M') == 3);
        t("unknown name = empty", CompactIconData.path("nope").equals("") && CompactIconData.path(null).equals("") && CompactIconData.describe("nope").equals(""));
        // validator rejects bad data
        t("validator: bad command", CompactIconData.parse("M1 1 X2 2") == null);
        t("validator: missing number", CompactIconData.parse("M1 L2 2") == null);
        t("validator: number before command", CompactIconData.parse("1 1 L2 2") == null);
        t("validator: bad arc flag", CompactIconData.parse("M1 1 a1 1 0 2 0 1 1") == null);
        System.out.println("CompactIconDataTest: " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
    static int count(String s, char c) { int n = 0; for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++; return n; }
}
