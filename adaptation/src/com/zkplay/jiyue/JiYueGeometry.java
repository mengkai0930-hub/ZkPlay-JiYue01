package com.zkplay.jiyue;

/**
 * Pure geometry for the JiYue 01 left-to-right 6K cockpit display.
 *
 * Screens: [0,2160) = driver, [2160,4320) = centre, [4320,6480) = passenger.
 * ZkPlay is allowed on screens 2+3 only. A panel that exposes only its own
 * smaller logical display is used in full: that is the safe single-window
 * fallback and never asks for coordinates outside that panel.
 */
public final class JiYueGeometry {
    public static final int PANEL_PX = 2160;
    public static final int FULL_LEFT = 2160;
    public static final int FULL_RIGHT = 6480;
    public static final int TWO_SCREEN_WIDTH = 4320;

    private JiYueGeometry() {}

    public static final class Bounds {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Bounds(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public int width() { return Math.max(0, right - left); }
        public int height() { return Math.max(0, bottom - top); }

        @Override
        public String toString() {
            return "(" + left + "," + top + "," + right + "," + bottom + ") " + width() + "x" + height();
        }
    }

    /**
     * @param displayWidth physical/logical canvas width reported for the activity display
     * @param displayHeight canvas height reported for the activity display
     * @return global window bounds to request. For the known 6480x960 panel this is
     *         exactly x=2160..6480, full height (2160,0,6480,960). Top/bottom
     *         insets remain the renderer's responsibility; this class never hides bars.
     */
    public static Bounds forDisplay(int displayWidth, int displayHeight) {
        int w = Math.max(0, displayWidth);
        int h = Math.max(0, displayHeight);
        if (w >= FULL_RIGHT) {
            return new Bounds(FULL_LEFT, 0, FULL_RIGHT, h);
        }
        if (w >= TWO_SCREEN_WIDTH) {
            // A logical display already covering only the two right-hand screens.
            return new Bounds(0, 0, w, h);
        }
        // Single-screen grant (2160 / 2032 / 2183 px) or any ordinary narrow display.
        return new Bounds(0, 0, w, h);
    }

    public static boolean isFullSixK(Bounds requested) {
        return requested != null && requested.left == FULL_LEFT && requested.right == FULL_RIGHT;
    }
}
