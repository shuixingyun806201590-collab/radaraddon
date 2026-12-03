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

    /** Long display scales use the existing header's mode-cycle control if the row is too narrow. */
    public static int modeKeyCount(int width, int farTextWidth) {
        if (width >= 184 && 142 + farWidth(farTextWidth) + GAP <= unlockX(width)) return 4;
        return 66 + farWidth(farTextWidth) + GAP <= unlockX(width) ? 1 : 0;
    }

    public static int modeKeyWidthForCount(int count, int index) {
        return count == 1 ? 28 : index == 3 ? 26 : 24;
    }

    public static int modeKeyWidth(int width, int index) {
        return compactModes(width) ? 28 : index == 3 ? 26 : 24;
    }

    public static int farX(int width) {
        int x = 4;
        for (int i = 0; i < modeKeyCount(width); i++) x += modeKeyWidth(width, i) + GAP;
        return x + 2 * (NEAR_KEY_WIDTH + GAP);
    }

    public static int farX(int width, int farTextWidth) {
        int x = 4, count = modeKeyCount(width, farTextWidth);
        for (int i = 0; i < count; i++) x += modeKeyWidthForCount(count, i) + GAP;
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
