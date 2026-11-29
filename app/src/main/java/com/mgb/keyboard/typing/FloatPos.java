package com.mgb.keyboard.typing;

/**
 * v0.75.0 (PLAN_SmartCase_Next Part 2: P7): where the floating Replace window is first put. Pure Java (tested by tools/FloatPosTest.java).
 *  - suffix(): portrait keeps the old pref names (rp_float_x / rp_float_y), landscape uses its own place (suffix "_l"), so a rotation never throws the place away.
 *  - firstPlace(): just above the keyboard, but NOT on top of the app's text field: the line of the cursor (curTop..curBottom, screen pixels, -1 = unknown)
 *    is kept free when there is room above it. Nothing fits = the old place above the keyboard.
 */
public final class FloatPos {
    private FloatPos() { }

    /** "" = portrait (old pref names), "_l" = landscape. */
    public static String suffix(int screenW, int screenH) { return screenH < screenW ? "_l" : ""; }

    public static boolean overlaps(int y, int h, int curTop, int curBottom) {
        if (curBottom <= curTop || curBottom < 0) return false;
        return y < curBottom && y + h > curTop;
    }

    /** {x, y} of the window (w x h) inside the bounds (left, top, right, bottom). kbTop = top of the keyboard on the screen. */
    public static int[] firstPlace(int x, int w, int h, int kbTop, int curTop, int curBottom, int left, int top, int right, int bottom, int gap, int margin) {
        int y0 = kbTop - h - gap;
        int y = y0;
        if (overlaps(y0, h, curTop, curBottom)) {
            int above = curTop - h - gap;   // (there is never room between the line and the keyboard: the window covers the line only when that room is smaller than the window)
            if (above >= top + margin) y = above;
        }
        return ReplaceFloat.clamp(x, y, w, h, left, top, right, bottom, margin);
    }
}
