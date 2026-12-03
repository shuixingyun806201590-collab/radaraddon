package com.yourname.radaraddon.client.display;

/** Pure geometry for the existing compact radar control row. */
public final class AirborneHudControls {
    public static final int GAP = 2;
    public static final int NEAR_KEY_WIDTH = 14;

    private AirborneHudControls() {}

    public static boolean compactModes(int width) {
        return width < 184;
    }

    public static int modeKeyCount(int width) {
        return compactModes(width) ? 1 : 4;
    }

    public static int modeKeyWidth(int width, int index) {
        return compactModes(width) ? 28 : index == 3 ? 26 : 24;
    }

    public static int farX(int width) {
        int x = 4;
        for (int i = 0; i < modeKeyCount(width); i++) x += modeKeyWidth(width, i) + GAP;
        return x + 2 * (NEAR_KEY_WIDTH + GAP);
    }

    public static int unlockX(int width) {
        return width - 26;
    }

    public static int farWidth(int textWidth) {
        return Math.max(NEAR_KEY_WIDTH, textWidth + 2);
    }

    public static boolean cycleHintFits(int width, int textWidth) {
        return farX(width) + farWidth(textWidth) + GAP <= unlockX(width);
    }
}
