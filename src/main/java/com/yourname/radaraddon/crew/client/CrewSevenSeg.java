package com.yourname.radaraddon.crew.client;

/**
 * SCOPE-M1 (card 3.4): the M1 sight's range readout as a seven-segment display - drawn as filled bars (no font, no texture, so
 * nothing of the reference picture goes into the mod). Segment bits: a = 1 top, b = 2 upper right, c = 4 lower right,
 * d = 8 bottom, e = 16 lower left, f = 32 upper left, g = 64 middle (the usual table). Pure. Top-level.
 */
public final class CrewSevenSeg {
    private CrewSevenSeg() {}

    public static final int A = 1, B = 2, C = 4, D = 8, E = 16, F = 32, G = 64;
    private static final int[] DIGITS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
    public static final int DIGITS_SHOWN = 4;

    /** Segment mask of one digit 0..9 (0 for anything else). */
    public static int mask(int digit) {
        return digit >= 0 && digit <= 9 ? DIGITS[digit] : 0;
    }

    /** The four masks of a reading, leading zeros shown (0200), clamped 0..9999. */
    public static int[] masks(int value) {
        int v = Math.max(0, Math.min(9999, value));
        int[] out = new int[DIGITS_SHOWN];
        for (int i = DIGITS_SHOWN - 1; i >= 0; i--) {
            out[i] = mask(v % 10);
            v /= 10;
        }
        return out;
    }

    /**
     * The bars of one digit with its top-left at (x, y) and height {@code h} (width h / 2, bar thickness max(1, h / 9)): one
     * {x0, y0, x1, y1} per lit segment.
     */
    public static int[][] bars(int mask, int x, int y, int h) {
        int w = Math.max(3, h / 2), t = Math.max(1, h / 9), mid = y + h / 2;
        int[][] all = {
                {x + t, y, x + w - t, y + t},                     // a
                {x + w - t, y + t, x + w, mid},                   // b
                {x + w - t, mid, x + w, y + h - t},               // c
                {x + t, y + h - t, x + w - t, y + h},             // d
                {x, mid, x + t, y + h - t},                       // e
                {x, y + t, x + t, mid},                           // f
                {x + t, mid - t / 2, x + w - t, mid - t / 2 + t}, // g
        };
        int n = Integer.bitCount(mask & 0x7F);
        int[][] out = new int[n][];
        int k = 0;
        for (int i = 0; i < 7; i++) if ((mask & (1 << i)) != 0) out[k++] = all[i];
        return out;
    }

    /** Digit advance (width + gap) for a digit height. */
    public static int advance(int h) {
        return Math.max(3, h / 2) + Math.max(2, h / 4);
    }
}
