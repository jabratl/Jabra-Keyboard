package com.mgb.keyboard.typing;

import java.util.List;

/**
 * v0.75.0 (PLAN_SmartCase_Next Part 2: P5, P6): small pure helpers for "jump to the match" and "Replace and next". Tested by tools/ReplaceNavTest.java.
 */
public final class ReplaceNav {
    private ReplaceNav() { }

    /**
     * P6: after the match that started at [oldStart] was replaced by a text of [replLen] characters, [newHits] is the match list of the NEW text.
     * Returns the index of the first match that starts at or after the end of the replacement (so a replacement that contains the Find text is not
     * replaced again), else 0 (wrap round) when there is any match, else -1.
     */
    public static int indexAfterReplace(List<ReplaceEngine.Hit> newHits, int oldStart, int replLen) {
        if (newHits == null || newHits.isEmpty()) return -1;
        int from = Math.max(0, oldStart) + Math.max(0, replLen);
        for (int i = 0; i < newHits.size(); i++) if (newHits.get(i).start >= from) return i;
        return 0;
    }

    /** P5: where the text of the source (src) starts inside the field: From cursor (part 1) starts at the cursor, the others at 0. */
    public static int fieldOffset(int part, int partCut) {
        return part == 1 ? Math.max(0, partCut) : 0;
    }

    /** P5: keeps a step inside 0 .. total - 1 (0 when there is no match). */
    public static int clampStep(int step, int total) {
        if (total <= 0) return 0;
        return Math.max(0, Math.min(step, total - 1));
    }
}
