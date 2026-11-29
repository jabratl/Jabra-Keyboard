package com.mgb.keyboard.typing;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * v0.24.0 (R1) ADVANCED FIND & REPLACE engine (pure Java, no Android classes, tested by tools/ReplaceEngineTest.java).
 * Never throws: every problem comes back as Result.err and the text is left untouched.
 *
 * Modes: TEXT (plain), WORD (whole word; boundary = letters, marks, digits, _), REGEX (Java regex, ^ and $ work per line).
 * Options: matchCase, escapes (TEXT / WORD only: \n \t \\ in Find / With).   (v0.42.0: the Bangla switch was removed; pack bit 8 stays reserved)
 * With (REGEX): $0 $& $1..$99 ${name} $$, backslash-n, backslash-t, double backslash, and case switches: backslash + capital U / L (until backslash + E), small u / l (next letter only).
 * With (TEXT / WORD): literal text (escapes only when the option is ON).
 * Safety: input up to MAX_TEXT characters, at most MAX_MATCHES matches, output up to MAX_OUT characters,
 *         a time budget for regex (a pattern that backtracks for ever is stopped and reported, never hangs the keyboard).
 */
public final class ReplaceEngine {

    private ReplaceEngine() { }

    public static final int MODE_TEXT = 0, MODE_WORD = 1, MODE_REGEX = 2;
    public static final String[] MODE_NAMES = { "Text", "Word", "Regex" };

    public static final int MAX_TEXT = 100000;
    public static final int MAX_MATCHES = 20000;
    public static final int MAX_OUT = 300000;
    public static final int MAX_HITS = 50;        // hits kept for the preview
    public static final long BUDGET_MS = 400;     // time budget of one run

    /** Options of one run. Default = Text mode, ignore case, escapes OFF. */
    public static final class Opt {
        public int mode = MODE_TEXT;
        public boolean matchCase = false;
        public boolean escapes = false;
        public boolean list = false;       // v0.31.0: Find holds several texts separated by | (Text / Word only); every one is replaced by With
        public boolean keepCase = false;   // v0.29.0: the replacement copies the case look of the found text (hello > world, Hello > World, HELLO > WORLD)
        public boolean smart = false;      // v0.41.0: smart matching (Text / Word only): a space, hyphen, apostrophe, accent, full-width form or long vowel in the text still matches (typing/ReplaceSmart.java)
        public boolean flex = false;       // v0.72.0: Find "secret world" also hits secret-world, secret_world, many spaces, a line break (Text / Word only; not in names mode)
        public boolean suffix = false;     // v0.72.0: Word mode: secret worlds / secret world's / secret worlds' also hit; the replacement gets the same ending (English)
        public boolean article = false;    // v0.73.0: a / an before the match follows the replacement (an orange > a banana); Text / Word only; not in names mode
        public java.util.BitSet asTyped = new java.util.BitSet();   // v0.74.0: 1-based match numbers whose replacement is written exactly as typed (no case / article / ending change). NOT packed, NOT stored
        public java.util.BitSet skip = new java.util.BitSet();      // v0.74.0: 1-based match numbers that are left alone ("skipped by you"). NOT packed, NOT stored
        public List<String> protect = null; // v0.41.0: never-change terms (typing/ReplaceProtect.java): a match that overlaps one of them is skipped. NOT packed into rp_opt (the panel keeps its own list)

        public Opt copy() {
            Opt o = new Opt();
            o.mode = mode; o.matchCase = matchCase; o.escapes = escapes; o.keepCase = keepCase; o.list = list; o.smart = smart; o.protect = protect;
            o.flex = flex; o.suffix = suffix; o.article = article;
            o.asTyped = (java.util.BitSet) asTyped.clone(); o.skip = (java.util.BitSet) skip.clone();
            return o;
        }

        /** v0.74.0: forget the per-hit choices (as typed / skip). */
        public void clearHits() { asTyped.clear(); skip.clear(); }

        /** v0.74.0: set the choice of the n-th match (1-based): 0 = normal, 1 = replace as typed, 2 = skip it. Out of range = ignored. */
        public void setHitMode(int n, int kind) {
            if (n < 1 || n > MAX_MATCHES) return;
            asTyped.clear(n); skip.clear(n);
            if (kind == 1) asTyped.set(n); else if (kind == 2) skip.set(n);
        }

        /** v0.74.0: the choice of the n-th match: 0 normal, 1 as typed, 2 skipped. */
        public int hitMode(int n) { return n < 1 ? 0 : skip.get(n) ? 2 : asTyped.get(n) ? 1 : 0; }
    }

    /** One match: position in the input, the found text and what it becomes. */
    public static final class Hit {
        public final int start, end;
        public final String found, repl;
        public int mark = 0;   // v0.74.0: 0 normal, 1 replaced as typed, 2 skipped by you (repl == found)
        Hit(int start, int end, String found, String repl) { this.start = start; this.end = end; this.found = found; this.repl = repl; }
    }

    public static final class Result {
        public String out = "";       // text after the replacement (= input when nothing changed or on error)
        public int count = 0;         // matches found
        public int changed = 0;       // matches replaced
        public int skipped = 0;       // v0.41.0: matches left alone because they touch a never-change term
        public int skippedByUser = 0; // v0.74.0: matches left alone because the person chose Skip for them (they stay counted in count)
        public boolean blank = false; // Find is empty
        public String err = null;     // null = ok
        public List<Hit> hits = new ArrayList<Hit>();   // first MAX_HITS matches (found + replacement) for the preview
        public List<Hit> edits = new ArrayList<Hit>();  // v0.37.1: EVERY replaced match (ascending, not overlapping) = what the field edit needs; empty on error
    }

    private static final class Timeout extends RuntimeException {
        private static final long serialVersionUID = 1L;
        Timeout() { super("timeout", null, false, false); }
    }

    /** CharSequence that stops a runaway regex: checks the clock every 4096 reads. */
    private static final class Guard implements CharSequence {
        private final CharSequence s;
        private final long end;
        private int n = 0;
        Guard(CharSequence s, long end) { this.s = s; this.end = end; }
        public char charAt(int i) {
            if ((++n & 0xFFF) == 0 && System.nanoTime() > end) throw new Timeout();
            return s.charAt(i);
        }
        public int length() { return s.length(); }
        public CharSequence subSequence(int a, int b) { return new Guard(s.subSequence(a, b), end); }
        @Override public String toString() { return s.toString(); }
    }

    // ------------------------------------------------------------------ public API

    /** Replace every match. */
    public static Result replaceAll(String text, String find, String with, Opt o) { return run(text, find, with, o, 1, Integer.MAX_VALUE); }

    /** Replace only the first match. */
    public static Result replaceFirst(String text, String find, String with, Opt o) { return run(text, find, with, o, 1, 1); }

    /** Replace only the n-th match (1-based). Other matches stay. count still says how many there are. */
    public static Result replaceNth(String text, String find, String with, Opt o, int n) { return run(text, find, with, o, n, n); }

    /** Count the matches (nothing is replaced). */
    public static int count(String text, String find, Opt o) {
        Result r = run(text, find, "", o, Integer.MAX_VALUE, Integer.MAX_VALUE);
        return r.err == null ? r.count : 0;
    }

    /** Replace the matches whose 1-based number is between first and last. */
    public static Result run(String text0, String find, String with0, Opt o0, int first, int last) {
        Result r = new Result();
        String text = text0 == null ? "" : text0;
        String with = with0 == null ? "" : with0;
        Opt o = o0 == null ? new Opt() : o0;
        r.out = text;
        try {
            if (find == null || find.length() == 0) { r.blank = true; return r; }
            if (text.length() > MAX_TEXT) { r.err = "Text is too long (more than " + MAX_TEXT + " characters)"; return r; }
            Pattern p;
            try {
                p = compile(find, o);
            } catch (PatternSyntaxException e) {
                r.err = "Pattern error: " + (e.getDescription() == null ? "?" : e.getDescription()) + (e.getIndex() >= 0 ? " (at " + e.getIndex() + ")" : "");
                return r;
            }
            String w = (o.mode != MODE_REGEX && o.escapes) ? unescape(with) : with;
            java.util.List<int[]> prot = (o.protect == null || o.protect.isEmpty()) ? null : ReplaceProtect.ranges(text, o.protect, o.matchCase);   // v0.41.0
            if (prot != null && prot.isEmpty()) prot = null;
            int skipped = 0;
            long end = System.nanoTime() + BUDGET_MS * 1000000L;
            Matcher m = p.matcher(new Guard(text, end));
            StringBuilder out = new StringBuilder(text.length() + 16);
            int pos = 0, idx = 0, changed = 0, prevEnd = 0, skippedUser = 0;
            // v0.72.0 / v0.73.0: Flex, Plural and Article work in Text / Word mode only and never in names mode (Opt.smart has its own matching)
            boolean extras = o.mode != MODE_REGEX && !o.smart;
            boolean flexOn = extras && o.flex && findHasInnerSpace(o.escapes ? unescape(find) : find);
            boolean sfxOn = extras && o.suffix && o.mode == MODE_WORD;
            boolean artOn = extras && o.article;
            while (m.find()) {
                if (prot != null && ReplaceProtect.overlaps(prot, m.start(), m.end())) { skipped++; prevEnd = m.end(); continue; }   // v0.41.0: never-change term: not counted, not replaced
                idx++;
                if (idx > MAX_MATCHES) { r.err = "Too many matches (more than " + MAX_MATCHES + "). Make Find more exact"; r.out = text; r.count = 0; r.changed = 0; r.hits.clear(); r.edits.clear(); return r; }
                boolean doIt = idx >= first && idx <= last;
                int start = m.start(), mend = m.end();
                String found = text.substring(start, mend);
                int hm = o.hitMode(idx);   // v0.74.0: 0 normal, 1 as typed, 2 skipped by the person
                if (hm == 2) {   // the match stays as it is; it keeps its number (count, step and Replace this still agree)
                    skippedUser++;
                    if (r.hits.size() < MAX_HITS) { Hit sh = new Hit(start, mend, found, found); sh.mark = 2; r.hits.add(sh); }
                    prevEnd = mend;
                    continue;
                }
                String rep = null;
                if (doIt || r.hits.size() < MAX_HITS) {
                    String base = o.mode == MODE_REGEX ? expand(with, m) : w;
                    if (hm == 1) rep = base;   // v0.74.0: as typed: no case, separator, ending or article change
                    else {
                        String sfx = sfxOn ? m.group("jsfx") : null;
                        String core = (sfx == null || sfx.length() == 0) ? found : found.substring(0, found.length() - sfx.length());
                        rep = base;
                        if (o.keepCase) rep = o.smart ? keepCaseProject(core, rep) : keepCase(core, rep);   // v0.70.0: smart case v2; v0.77.0: names mode (Fix) uses it too, with proper names protected
                        if (flexOn) rep = carrySeparators(core, rep);                                      // v0.72.0
                        if (sfx != null && sfx.length() > 0) rep = withSuffix(rep, sfx);                    // v0.72.0
                        if (artOn) {                                                                        // v0.73.0: a / an before the match follows the replacement
                            int a = articleStart(text, start, prevEnd);
                            if (a >= 0 && !(prot != null && ReplaceProtect.overlaps(prot, a, start))) {
                                String oldArt = text.substring(a, start - 1);
                                String na = articleFor(base, oldArt, isShout(core));
                                if (na != null && !na.equalsIgnoreCase(oldArt)) { rep = na + " " + rep; found = text.substring(a, mend); start = a; }
                            }
                        }
                    }
                }
                if (doIt) {
                    out.append(text, pos, start);
                    out.append(rep);
                    pos = mend;
                    changed++;
                    Hit eh = new Hit(start, mend, found, rep); eh.mark = hm;
                    r.edits.add(eh);
                    if (out.length() > MAX_OUT) { r.err = "Result would be too long"; r.out = text; r.count = 0; r.changed = 0; r.hits.clear(); r.edits.clear(); return r; }
                }
                if (r.hits.size() < MAX_HITS) { Hit hh = new Hit(start, mend, found, rep == null ? found : rep); hh.mark = hm; r.hits.add(hh); }
                prevEnd = mend;
            }
            out.append(text, pos, text.length());
            r.count = idx;
            r.changed = changed;
            r.skipped = skipped;
            r.skippedByUser = skippedUser;
            if (out.length() > MAX_OUT) { r.err = "Result would be too long"; r.out = text; r.changed = 0; r.edits.clear(); return r; }
            r.out = changed == 0 ? text : out.toString();
        } catch (Timeout t) {
            r.err = "Too slow: this pattern is too complex";
            r.out = text; r.count = 0; r.changed = 0; r.hits.clear(); r.edits.clear();
        } catch (StackOverflowError so) {
            r.err = "Pattern is too complex";
            r.out = text; r.count = 0; r.changed = 0; r.hits.clear(); r.edits.clear();
        } catch (RuntimeException e) {
            r.err = "Could not run this replace";
            r.out = text; r.count = 0; r.changed = 0; r.hits.clear(); r.edits.clear();
        }
        return r;
    }

    /** v0.29.0: copy the case look of found onto rep. ALL CAPS (2+ letters) > UPPER; Capitalized > first letter of each word upper; all small / mixed / no letters > unchanged. Never throws. */
    /**
     * v0.70.0 SMART CASE v2: the replacement takes the case look of the found text, WORD BY WORD (not only "all caps" / "every word capital").
     *   secret world > mystery world        Secret World > Mystery World
     *   Secret world > Mystery world        SECRET WORLD > MYSTERY WORLD
     * The case you typed in the replacement does not matter (Mystery World / mystery world give the same result).
     * Rules: found words are L (lower), C (Capital first), U (ALL CAPS, 2+ letters), S (one capital letter, counts as C), M (mixed, e.g. iPhone) or N (no case, e.g. Bangla).
     * Whole found text ALL CAPS = whole replacement in capitals. Otherwise replacement word number j gets the look of found word number j; extra words copy the last found word.
     * M / N found words leave the replacement word as typed. Words of the replacement that are special are never re-cased: NASA, iPhone, McDonald, the pronoun I.
     * A replacement typed fully in capitals is kept as typed (unless found is ALL CAPS). Names mode (Opt.smart, Project Fix, Fix names) uses keepCaseProject = the same look rules, but a replacement word typed with a capital is never lowered (v0.77.0; keepCaseNames is the old rule, no longer called).
     */
    public static String keepCase(String found, String rep) { return keepCaseImpl(found, rep, false); }

    /**
     * v0.77.0: the same word-by-word smart case for NAMES mode (Opt.smart = Project Fix / Fix names / smart: rules).
     * Same look rules as keepCase, with ONE safeguard: a replacement word that you typed with a capital (a proper name: Jiuzhou, Rahul, Land) is NEVER made lower case, and the Title Case small-word rule never lowers it.
     * Words you typed in lower case follow the look of the found text (found "Nine Provinces Divine Land" or "NINE PROVINCES" > Jiuzhou Divine Land / JIUZHOU DIVINE LAND; found "Secret world" + "mystery world" > Mystery world).
     * Found text without any capital leaves the replacement as typed (ramu > Rahul stays Rahul).
     */
    public static String keepCaseProject(String found, String rep) { return keepCaseImpl(found, rep, true); }

    private static String keepCaseImpl(String found, String rep, boolean names) {
        try {
            if (found == null || rep == null || rep.length() == 0) return rep;
            char[] fp = wordLooks(found);
            int n = fp.length;
            if (n == 0) return rep;
            boolean cased = false, onlyUpper = true; int letters = 0;
            for (char c : fp) {
                if (c != 'N') cased = true;
                if (c == 'L' || c == 'C' || c == 'M' || c == 'N') onlyUpper = false;
            }
            if (!cased) return rep;
            for (int i = 0; i < found.length(); ) { int cp = found.codePointAt(i); i += Character.charCount(cp); if (Character.isUpperCase(cp) || Character.isLowerCase(cp)) letters++; }
            if (onlyUpper && letters >= 2) return rep.toUpperCase(Locale.ROOT);
            char[] rl = wordLooks(rep);
            boolean repCased = false, repAllCaps = true;
            for (char c : rl) { if (c != 'N') repCased = true; if (c == 'L' || c == 'C' || c == 'M') repAllCaps = false; }
            if (!repCased) return rep;
            int repLetters = 0;
            for (int i = 0; i < rep.length(); ) { int cp = rep.codePointAt(i); i += Character.charCount(cp); if (Character.isUpperCase(cp) || Character.isLowerCase(cp)) repLetters++; }
            if (repAllCaps && repLetters >= 2) return rep;   // typed in capitals on purpose (acronym, shout): as typed
            // v0.71.0: a Title Case look keeps the small words small (Mystery Land of Fire). Only English small words, never the first or the last word.
            boolean allTitle = true;
            for (char c : fp) if (c != 'C' && c != 'S') allTitle = false;
            java.util.List<String> fw = wordList(found);
            StringBuilder sb = new StringBuilder(rep.length());
            int j = 0, i = 0, gapStart = 0;
            while (i < rep.length()) {
                int cp = rep.codePointAt(i);
                if (!Character.isLetter(cp)) { sb.appendCodePoint(cp); i += Character.charCount(cp); continue; }
                int e = i;
                while (e < rep.length()) { int c2 = rep.codePointAt(e); if (!Character.isLetter(c2)) break; e += Character.charCount(c2); }
                String w = rep.substring(i, e);
                char look = fp[Math.min(j, n - 1)];
                char own = rl[j];
                boolean fixed = own == 'M' || own == 'U' || w.equals("I");
                boolean proper = names && (own == 'C' || own == 'S');   // v0.77.0: typed with a capital in names mode = a proper name, never lowered
                if (!fixed && !proper && (look == 'C' || look == 'S') && j > 0 && j < rl.length - 1 && isSmall(w)
                        && (j >= n || (allTitle && !isSmall(fw.get(j)))) && !startsPart(rep.substring(gapStart, i))) {
                    sb.append(w.toLowerCase(Locale.ROOT));
                } else {
                    sb.append(fixed || (proper && look == 'L') ? w : applyLook(w, look));
                }
                j++; i = e; gapStart = e;
            }
            return sb.toString();
        } catch (RuntimeException e) { return rep; }
    }

    /** v0.71.0: English small words that a Title Case text keeps in lower case (not the first, not the last word). */
    static final java.util.Set<String> SMALL = new java.util.HashSet<String>(java.util.Arrays.asList(
        "of", "the", "and", "a", "an", "in", "on", "at", "to", "for", "by", "or", "nor", "but", "as", "vs", "per", "via", "from", "with", "into"));

    static boolean isSmall(String w) { return w != null && SMALL.contains(w.toLowerCase(Locale.ROOT)); }

    /** v0.71.0: the words (runs of letters) of s, same splitting as wordLooks. */
    static java.util.List<String> wordList(String s) {
        java.util.ArrayList<String> l = new java.util.ArrayList<String>();
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            if (!Character.isLetter(cp)) { i += Character.charCount(cp); continue; }
            int e = i;
            while (e < s.length()) { int c2 = s.codePointAt(e); if (!Character.isLetter(c2)) break; e += Character.charCount(c2); }
            l.add(s.substring(i, e));
            i = e;
        }
        return l;
    }

    /** v0.71.0: true when the text between two words starts a new part of a title (colon, dash, ? or !): the next word is then written with a capital. */
    private static boolean startsPart(CharSequence gap) {
        for (int k = 0; k < gap.length(); k++) { char c = gap.charAt(k); if (c == ':' || c == '?' || c == '!' || c == '\u2014' || c == '\u2013') return true; }
        return false;
    }

    /** v0.70.0: the look of every word (run of letters) of s: L lower, C Capital, U ALL CAPS (2+ letters), S one capital letter, M mixed, N no case at all. */
    static char[] wordLooks(String s) {
        java.util.ArrayList<Character> l = new java.util.ArrayList<Character>();
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            if (!Character.isLetter(cp)) { i += Character.charCount(cp); continue; }
            int up = 0, low = 0, k = 0; boolean firstUp = false, restLow = true;
            while (i < s.length()) {
                int c = s.codePointAt(i);
                if (!Character.isLetter(c)) break;
                i += Character.charCount(c);
                if (Character.isUpperCase(c)) { up++; if (k == 0) firstUp = true; else restLow = false; }
                else if (Character.isLowerCase(c)) low++;
                k++;
            }
            char look;
            if (up + low == 0) look = 'N';
            else if (up == 0) look = 'L';
            else if (low == 0) look = (up >= 2) ? 'U' : 'S';
            else look = (firstUp && restLow) ? 'C' : 'M';
            l.add(Character.valueOf(look));
        }
        char[] r = new char[l.size()];
        for (int q = 0; q < r.length; q++) r[q] = l.get(q).charValue();
        return r;
    }

    private static String applyLook(String w, char look) {
        if (look == 'M' || look == 'N') return w;
        StringBuilder sb = new StringBuilder(w.length());
        boolean first = true;
        for (int i = 0; i < w.length(); ) {
            int cp = w.codePointAt(i); i += Character.charCount(cp);
            if (look == 'L') sb.appendCodePoint(Character.toLowerCase(cp));
            else if (look == 'U') sb.appendCodePoint(Character.toUpperCase(cp));
            else sb.appendCodePoint(first ? Character.toUpperCase(cp) : Character.toLowerCase(cp));   // C / S
            first = false;
        }
        return sb.toString();
    }

    /** The older careful rule (v0.29.0): never makes a replacement lower-case. Not called any more since v0.77.0 (names mode uses keepCaseProject); kept because it is public and tested. */
    public static String keepCaseNames(String found, String rep) {
        try {
            if (found == null || rep == null || rep.length() == 0) return rep;
            int letters = 0, up = 0, low = 0;
            for (int i = 0; i < found.length(); ) {
                int cp = found.codePointAt(i); i += Character.charCount(cp);
                if (!Character.isLetter(cp)) continue;
                letters++;
                if (Character.isUpperCase(cp)) up++; else if (Character.isLowerCase(cp)) low++;
            }
            if (letters == 0 || up == 0) return rep;
            if (low == 0 && letters >= 2 && up == letters) return rep.toUpperCase(Locale.ROOT);
            // Capitalized: every word of found starts with a capital and has no other capital
            boolean title = true, startWord = true;
            for (int i = 0; i < found.length(); ) {
                int cp = found.codePointAt(i); i += Character.charCount(cp);
                if (!Character.isLetter(cp)) { startWord = true; continue; }
                if (startWord && !Character.isUpperCase(cp)) { title = false; break; }
                if (!startWord && Character.isUpperCase(cp)) { title = false; break; }
                startWord = false;
            }
            if (!title) return rep;
            StringBuilder sb = new StringBuilder(rep.length());
            boolean sw = true;
            for (int i = 0; i < rep.length(); ) {
                int cp = rep.codePointAt(i); i += Character.charCount(cp);
                if (Character.isLetter(cp)) { sb.appendCodePoint(sw ? Character.toUpperCase(cp) : cp); sw = false; }
                else { sb.appendCodePoint(cp); sw = true; }
            }
            return sb.toString();
        } catch (RuntimeException e) { return rep; }
    }


    // ------------------------------------------------------------------ v0.72.0: FLEX (separators) and PLURAL / possessive ending (Word mode)

    /** Separator run of Flex: any white space, no-break / narrow / figure space, hyphen (also U+2010, U+2011), underscore. Simple on purpose: no nested quantifier. */
    static final String SEP = "[\\s\\u00A0\\u202F\\u2007\\u2010\\u2011_\\-]+";
    private static final Pattern SEP_RE = Pattern.compile(SEP);

    /** True when Find has a space run BETWEEN two non-space characters (a leading / trailing space is never flexible). */
    static boolean findHasInnerSpace(String f) {
        if (f == null) return false;
        int a = 0, b = f.length();
        while (a < b && f.charAt(a) == ' ') a++;
        while (b > a && f.charAt(b - 1) == ' ') b--;
        return a < b && f.substring(a, b).indexOf(' ') >= 0;
    }

    /** Regex of a plain Find text with flexible separators, or null when Find has no inner space. Leading / trailing spaces stay literal. */
    static String flexBody(String f) {
        if (!findHasInnerSpace(f)) return null;
        int n = f.length(), a = 0, b = n;
        while (a < b && f.charAt(a) == ' ') a++;
        while (b > a && f.charAt(b - 1) == ' ') b--;
        StringBuilder sb = new StringBuilder();
        if (a > 0) sb.append(Pattern.quote(f.substring(0, a)));
        int i = a;
        while (i < b) {
            if (f.charAt(i) == ' ') { while (i < b && f.charAt(i) == ' ') i++; sb.append(SEP); }
            else { int j = i; while (j < b && f.charAt(j) != ' ') j++; sb.append(Pattern.quote(f.substring(i, j))); i = j; }
        }
        if (b < n) sb.append(Pattern.quote(f.substring(b)));
        return sb.toString();
    }

    /**
     * v0.72.0: when found (Flex hit) and rep have the same number of words, the separators of found are copied into rep:
     * secret-world > mystery world gives mystery-world; Secret   World gives Mystery   World. Different word count (or a rep without spaces) = rep as typed.
     * Found separators that are all a single space leave rep untouched (a double space typed in rep stays). Never throws.
     */
    public static String carrySeparators(String found, String rep) {
        try {
            if (found == null || rep == null || rep.length() == 0) return rep;
            if (rep.charAt(0) == ' ' || rep.charAt(rep.length() - 1) == ' ' || rep.indexOf(' ') < 0) return rep;
            String[] rw = rep.split(" +", -1);
            List<String> seps = new ArrayList<String>();
            boolean allSingleSpace = true;
            Matcher m = SEP_RE.matcher(found);
            while (m.find()) {
                if (m.start() == 0 || m.end() == found.length()) return rep;   // found starts / ends with a separator: not a plain words match
                seps.add(m.group());
                if (!" ".equals(m.group())) allSingleSpace = false;
            }
            if (seps.size() != rw.length - 1 || allSingleSpace) return rep;
            StringBuilder sb = new StringBuilder(rep.length() + 8);
            for (int i = 0; i < rw.length; i++) { sb.append(rw[i]); if (i < seps.size()) sb.append(seps.get(i)); }
            return sb.toString();
        } catch (RuntimeException e) { return rep; }
    }

    private static boolean ascii(char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }
    private static boolean vowel(char c) { return "aeiouAEIOU".indexOf(c) >= 0; }

    /** v0.72.0: English plural of the last word of rep (ies / es / s), or null when rep does not end with an ASCII letter word (Bangla, digits, punctuation). Keeps capitals: BOX > BOXES. */
    public static String pluralOf(String rep) {
        if (rep == null || rep.length() == 0) return null;
        int n = rep.length();
        if (!ascii(rep.charAt(n - 1))) return null;
        int a = n;
        while (a > 0 && Character.isLetter(rep.charAt(a - 1))) { if (!ascii(rep.charAt(a - 1))) return null; a--; }
        String lw = rep.substring(a).toLowerCase(Locale.ROOT);
        boolean up = Character.isUpperCase(rep.charAt(n - 1)) && lw.length() > 1 && Character.isUpperCase(rep.charAt(n - 2));
        char l = lw.charAt(lw.length() - 1);
        if (l == 'y' && lw.length() >= 2 && !vowel(lw.charAt(lw.length() - 2))) return rep.substring(0, n - 1) + (up ? "IES" : "ies");
        String add = (l == 's' || l == 'x' || l == 'z' || lw.endsWith("ch") || lw.endsWith("sh")) ? "es" : "s";
        return rep + (up ? add.toUpperCase(Locale.ROOT) : add);
    }

    /**
     * v0.72.0: puts the ending that was found after the match back after the replacement.
     * 's / 's (possessive) are copied as they are; s' is the plural plus the apostrophe; s / es become the English plural of the last rep word.
     * When rep cannot take an English ending (Bangla, digits, punctuation at the end) the ending is copied as found.
     */
    public static String withSuffix(String rep, String sfx) {
        try {
            if (sfx == null || sfx.length() == 0 || rep == null) return rep;
            char c0 = sfx.charAt(0);
            if (c0 == '\'' || c0 == '\u2019') return rep + sfx;
            char last = sfx.charAt(sfx.length() - 1);
            String pl = pluralOf(rep);
            if (pl == null) return rep + sfx;
            if ((last == '\'' || last == '\u2019') && sfx.length() >= 2) return pl + last;
            return pl;
        } catch (RuntimeException e) { return rep == null ? null : rep + sfx; }
    }

    // ------------------------------------------------------------------ v0.73.0: a / an

    private static final Pattern HUSH = Pattern.compile("^(?:hour|honest|honou?r|heir)");
    /** u- words that start with a "yoo" sound (a university), the rest (an umbrella, an unusual) take "an". */
    private static final Pattern YOO = Pattern.compile("^(?:uni(?!m|n|dent|dea|ll)|use|usu|uti|ute|uta|uku|ukr|ur[aiou]|ubiq|ubu|unanim|utopi|ulys|ufo|uvul)");

    /** English: does the word start with a vowel SOUND (an hour, an umbrella) or not (a university, a one-off)? lw = lower case, ASCII, at least 1 letter. */
    static boolean anSound(String lw) {
        char c = lw.charAt(0);
        if (c == 'h') return HUSH.matcher(lw).find();
        if (!vowel(c)) return false;
        if (c == 'e') return !(lw.startsWith("eu") || lw.startsWith("ew"));
        if (c == 'o') return !(lw.startsWith("once") || (lw.startsWith("one") && !lw.startsWith("oner")));
        if (c == 'u') return !YOO.matcher(lw).find();
        return true;
    }

    /**
     * The article for nextWord, written like oldArticle (a / A / an / An / AN). null = not sure, leave the text alone:
     * the word does not start with an ASCII letter (Bangla, digit, quote), or it is an acronym in capitals (a NASA / an FBI cannot be guessed).
     * A single letter (X-ray, I-beam, T-shirt) is read by its name: A E F H I L M N O R S X take "an". shout = the found words are ALL CAPS (A > AN).
     */
    public static String articleFor(String nextWord, String oldArticle, boolean shout) {
        try {
            if (nextWord == null || oldArticle == null || oldArticle.length() == 0 || nextWord.length() == 0) return null;
            int e = 0;
            while (e < nextWord.length() && ascii(nextWord.charAt(e))) e++;
            if (e == 0) return null;
            if (e < nextWord.length() && Character.isLetter(nextWord.charAt(e))) return null;   // a non-ASCII letter follows: not an English word
            String w = nextWord.substring(0, e);
            boolean an;
            if (w.length() == 1) an = "aefhilmnorsxAEFHILMNORSX".indexOf(w.charAt(0)) >= 0;
            else {
                if (w.equals(w.toUpperCase(Locale.ROOT))) return null;   // acronym
                an = anSound(w.toLowerCase(Locale.ROOT));
            }
            String art = an ? "an" : "a";
            boolean allUp = oldArticle.length() >= 2 && oldArticle.equals(oldArticle.toUpperCase(Locale.ROOT));
            boolean cap = Character.isUpperCase(oldArticle.charAt(0));
            if (allUp || (shout && cap)) return art.toUpperCase(Locale.ROOT);
            return cap ? (an ? "An" : "A") : art;
        } catch (RuntimeException ex) { return null; }
    }

    public static String articleFor(String nextWord, String oldArticle) { return articleFor(nextWord, oldArticle, false); }

    /** True when the found words are in capitals only (2+ letters): then a single capital A is written AN, not An. */
    private static boolean isShout(String core) {
        char[] l = wordLooks(core);
        if (l.length == 0) return false;
        int letters = 0;
        for (char c : l) if (c != 'U') return false;
        for (int i = 0; i < core.length(); i++) if (Character.isLetter(core.charAt(i))) letters++;
        return letters >= 2;
    }

    /**
     * v0.73.0: index where the article word starts when the text directly before [start] is  <article><ONE space>  and the article is the whole word a / an (any case),
     * else -1. The article must start after prevEnd (never inside the previous match). Two spaces, a tab or a line break in between = -1.
     */
    static int articleStart(String text, int start, int prevEnd) {
        if (start < 2 || text.charAt(start - 1) != ' ') return -1;
        int e = start - 1, a;
        char c1 = text.charAt(e - 1);
        if ((c1 == 'n' || c1 == 'N') && e >= 2 && (text.charAt(e - 2) == 'a' || text.charAt(e - 2) == 'A')) a = e - 2;
        else if (c1 == 'a' || c1 == 'A') a = e - 1;
        else return -1;
        if (a < prevEnd) return -1;
        if (a > 0) {
            int cp = text.codePointBefore(a);
            if (Character.isLetterOrDigit(cp) || cp == '_' || Character.getType(cp) == Character.NON_SPACING_MARK || Character.getType(cp) == Character.COMBINING_SPACING_MARK) return -1;
        }
        return a;
    }

    // ------------------------------------------------------------------ pattern

    static boolean isZw(int cp) { return cp == 0x200C || cp == 0x200D; }

    /** v0.31.0: the texts of a list Find: split at |, empty ones dropped, no duplicates, longest first. */
    public static List<String> listParts(String find, Opt o) {
        List<String> out = new ArrayList<String>();
        if (find == null) return out;
        for (String x : find.split("\\|", -1)) {
            String f = o != null && o.escapes ? unescape(x) : x;
            if (f.length() == 0 || out.contains(f)) continue;
            out.add(f);
        }
        java.util.Collections.sort(out, new java.util.Comparator<String>() { public int compare(String a, String b) { return b.length() - a.length(); } });
        return out;
    }

    /** v0.31.0: the regex text of ONE plain Find text (quoted, or smart). v0.42.0: no Bangla branches any more. */
    private static String body(String f0, Opt o) {
        if (o.smart) { String sp = ReplaceSmart.pattern(f0); if (sp != null) return sp; }   // v0.41.0: smart matching (null = not usable, the normal pattern below)
        if (f0.length() == 0) return "(?!)";   // an empty Find never matches (same as before)
        if (o.flex) { String fx = flexBody(f0); if (fx != null) return fx; }   // v0.72.0: spaces in Find also match - _ white space / no-break space (never in names mode: smart returned above)
        return Pattern.quote(f0);
    }

    /** Builds the Pattern of a Find text. Throws PatternSyntaxException (REGEX mode only). */
    static Pattern compile(String find, Opt o) {
        int flags = 0;
        if (!o.matchCase) flags |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        if (o.mode == MODE_REGEX) return Pattern.compile(find, flags | Pattern.MULTILINE);
        StringBuilder sb = new StringBuilder();
        if (o.mode == MODE_WORD) sb.append("(?<![\\p{L}\\p{M}\\p{N}_])");
        if (o.list) {   // v0.31.0: a | b | c  (longest first, so "category" wins over "cat")
            List<String> parts = listParts(find, o);
            if (parts.isEmpty()) sb.append("(?!)");
            else {
                sb.append("(?:");
                for (int i = 0; i < parts.size(); i++) { if (i > 0) sb.append('|'); sb.append(body(parts.get(i), o)); }
                sb.append(")");
            }
        } else sb.append(body(o.escapes ? unescape(find) : find, o));
        if (o.mode == MODE_WORD && o.suffix && !o.smart) sb.append("(?<jsfx>'s|\\u2019s|s'|s\\u2019|es|s)?");   // v0.72.0: plural / possessive ending of a whole word (captured, put back after the replacement)
        if (o.mode == MODE_WORD) sb.append("(?![\\p{L}\\p{M}\\p{N}_])");
        return Pattern.compile(sb.toString(), flags);
    }

    /** \n -> newline, \t -> tab, \\ -> backslash. Any other backslash stays. */
    public static String unescape(String s) {
        if (s == null) return "";
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char d = s.charAt(i + 1);
                if (d == 'n') { b.append('\n'); i++; continue; }
                if (d == 't') { b.append('\t'); i++; continue; }
                if (d == '\\') { b.append('\\'); i++; continue; }
            }
            b.append(c);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ With (REGEX)

    /** Expands $0 $& $1..$99 ${name} $$ and the backslash codes (n t, double backslash, U L E, small u l) for one match. An unknown group stays as written. */
    static String expand(String w, Matcher m) {
        StringBuilder sb = new StringBuilder();
        int mode = 0, once = 0;   // mode: 1 upper, 2 lower; once: 1 upper, 2 lower (next letter only)
        int n = w.length();
        int i = 0;
        while (i < n) {
            char c = w.charAt(i);
            String piece = null;
            int adv = 1;
            if (c == '\\' && i + 1 < n) {
                char d = w.charAt(i + 1);
                adv = 2;
                if (d == 'n') piece = "\n";
                else if (d == 't') piece = "\t";
                else if (d == '\\') piece = "\\";
                else if (d == '$') piece = "$";
                else if (d == 'U') { mode = 1; piece = ""; }
                else if (d == 'L') { mode = 2; piece = ""; }
                else if (d == 'E') { mode = 0; once = 0; piece = ""; }
                else if (d == 'u') { once = 1; piece = ""; }
                else if (d == 'l') { once = 2; piece = ""; }
                else { piece = "\\"; adv = 1; }
            } else if (c == '$' && i + 1 < n) {
                char d = w.charAt(i + 1);
                adv = 2;
                if (d == '$') piece = "$";
                else if (d == '&') piece = m.group();
                else if (d >= '0' && d <= '9') {
                    int g = d - '0';
                    if (i + 2 < n && w.charAt(i + 2) >= '0' && w.charAt(i + 2) <= '9' && g * 10 + (w.charAt(i + 2) - '0') <= m.groupCount()) {
                        g = g * 10 + (w.charAt(i + 2) - '0');
                        adv = 3;
                    }
                    if (g <= m.groupCount()) { String s = m.group(g); piece = s == null ? "" : s; }
                    else { piece = "$" + d; }
                } else if (d == '{') {
                    int e = w.indexOf('}', i + 2);
                    if (e > i + 2) {
                        try {
                            String s = m.group(w.substring(i + 2, e));
                            piece = s == null ? "" : s;
                            adv = e + 1 - i;
                        } catch (IllegalArgumentException ex) { piece = null; adv = 1; }
                    }
                }
                if (piece == null) { piece = "$"; adv = 1; }
            }
            if (piece == null) {
                int cp = w.codePointAt(i);
                adv = Character.charCount(cp);
                piece = w.substring(i, i + adv);
            }
            i += adv;
            if (piece.length() == 0) continue;
            if (mode == 1) piece = piece.toUpperCase(Locale.ROOT);
            else if (mode == 2) piece = piece.toLowerCase(Locale.ROOT);
            if (once != 0) {
                int k = Character.charCount(piece.codePointAt(0));
                String h = piece.substring(0, k);
                h = once == 1 ? h.toUpperCase(Locale.ROOT) : h.toLowerCase(Locale.ROOT);
                piece = h + piece.substring(k);
                once = 0;
            }
            sb.append(piece);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ texts for the panel

    private static String vis(String s, int max) {
        if (s == null) return "";
        String t = s.replace("\n", "\u23CE").replace("\t", "\u21E5");
        if (t.length() > max) t = t.substring(0, max) + "\u2026";
        return t;
    }

    /** One preview line: ...before [found -> replacement] after... (new lines shown as a return sign). */
    public static String line(String text, Hit h, int ctx) {
        if (text == null || h == null) return "";
        int a = Math.max(0, h.start - ctx);
        int b = Math.min(text.length(), h.end + ctx);
        if (a > 0 && a < text.length() && Character.isLowSurrogate(text.charAt(a))) a--;
        if (b < text.length() && b > 0 && Character.isLowSurrogate(text.charAt(b))) b++;
        String f = h.found.length() == 0 ? "\u2205" : vis(h.found, 40);
        String r = h.repl.length() == 0 ? "\u2205" : vis(h.repl, 40);
        return (a > 0 ? "\u2026" : "") + vis(text.substring(a, h.start), 60) + "[" + f + " \u2192 " + r + "]" + vis(text.substring(h.end, b), 60) + (b < text.length() ? "\u2026" : "");
    }

    /**
     * v0.26.0 (R3): the same preview line as line(), but in 4 pieces {before, found, replacement, after}, so the panel can draw the found text bold and
     * the replacement in the accent colour. before + "[" + found + " \u2192 " + replacement + "]" + after == line(text, h, ctx).
     */
    public static String[] lineParts(String text, Hit h, int ctx) {
        if (text == null || h == null) return new String[] { "", "", "", "" };
        int a = Math.max(0, h.start - ctx);
        int b = Math.min(text.length(), h.end + ctx);
        if (a > 0 && a < text.length() && Character.isLowSurrogate(text.charAt(a))) a--;
        if (b < text.length() && b > 0 && Character.isLowSurrogate(text.charAt(b))) b++;
        String f = h.found.length() == 0 ? "\u2205" : vis(h.found, 40);
        String r = h.repl.length() == 0 ? "\u2205" : vis(h.repl, 40);
        return new String[] {
            (a > 0 ? "\u2026" : "") + vis(text.substring(a, h.start), 60),
            f, r,
            vis(text.substring(h.end, b), 60) + (b < text.length() ? "\u2026" : "") };
    }

    /** Status line under the fields. */
    public static String info(Result r) {
        if (r == null) return "";
        if (r.err != null) return r.err;
        if (r.blank) return "Type what to find";
        String kept = r.skipped > 0 ? "  \u00B7  " + r.skipped + " kept (never change)" : "";   // v0.41.0
        if (r.skippedByUser > 0) kept += "  \u00B7  " + r.skippedByUser + " skipped by you";   // v0.74.0
        if (r.count == 0) return "No match" + kept;
        return (r.count == 1 ? "1 match" : r.count + " matches") + kept;
    }

    // ------------------------------------------------------------------ options <-> one number (pref rp_opt)

    public static int pack(Opt o) {
        if (o == null) return pack(new Opt());
        int mode = o.mode < 0 || o.mode > 2 ? 0 : o.mode;
        return mode | (o.matchCase ? 4 : 0) | (o.escapes ? 16 : 0) | (o.keepCase ? 32 : 0) | (o.list ? 64 : 0) | (o.smart ? 128 : 0) | (o.flex ? 256 : 0) | (o.suffix ? 512 : 0) | (o.article ? 1024 : 0);
    }

    public static Opt unpack(int v) {
        Opt o = new Opt();
        if (v < 0) return o;
        int mode = v & 3;
        o.mode = mode > 2 ? 0 : mode;
        o.matchCase = (v & 4) != 0;
        // v0.42.0: bit 8 (old Bangla switch) is RESERVED: ignored here, never written by pack()
        o.escapes = (v & 16) != 0;
        o.keepCase = (v & 32) != 0;
        o.list = (v & 64) != 0;
        o.smart = (v & 128) != 0;
        o.flex = (v & 256) != 0;      // v0.72.0
        o.suffix = (v & 512) != 0;    // v0.72.0
        o.article = (v & 1024) != 0;  // v0.73.0
        return o;
    }
}
