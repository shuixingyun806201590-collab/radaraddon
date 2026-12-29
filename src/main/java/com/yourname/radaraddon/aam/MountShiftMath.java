package com.yourname.radaraddon.aam;

/** Shift arithmetic in half pixels. Low three bytes keep the legacy integer coordinates. */
public final class MountShiftMath {
    private MountShiftMath() {}

    public static int pack(int x2, int y2, int z2) {
        return (x2 >> 1 & 255) | (y2 >> 1 & 255) << 8 | (z2 >> 1 & 255) << 16
                | (x2 & 1) << 24 | (y2 & 1) << 25 | (z2 & 1) << 26;
    }

    public static int half(int packed, int axis) {
        return 2 * (byte)(packed >> (8 * axis)) + (packed >> (24 + axis) & 1);
    }

    public static int set(int packed, int axis, int value, int limitPx) {
        int next = Math.max(-2 * limitPx, Math.min(2 * limitPx, value));
        return pack(axis == 0 ? next : half(packed, 0), axis == 1 ? next : half(packed, 1),
                axis == 2 ? next : half(packed, 2));
    }

    /** Quantise displacement, preserving a pre-existing fractional starting coordinate. */
    public static int drag(double blocks, boolean fine) {
        int step = fine ? 1 : 2;
        return (int)Math.copySign(Math.round(Math.abs(blocks) * 32 / step) * step, blocks);
    }

    /** Closest point on the axis to a unit ray. Parallel axes cannot be picked. */
    public static double projection(double rayDotAxis, double originDotRay, double originDotAxis) {
        double det = 1.0 - rayDotAxis * rayDotAxis;
        return det < 1e-6 ? Double.NaN : (originDotAxis - rayDotAxis * originDotRay) / det;
    }

    /** Return signed (axis + 1), selecting a bijective mapping of a face onto screen right/up. */
    public static int arrow(int normal, boolean vertical, double[] right, double[] up) {
        int a = (normal + 1) % 3, b = (normal + 2) % 3;
        boolean swap = Math.abs(right[a]) + Math.abs(up[b]) < Math.abs(right[b]) + Math.abs(up[a]);
        int axis = vertical ^ swap ? b : a;
        return (vertical ? up[axis] : right[axis]) < 0 ? -(axis + 1) : axis + 1;
    }
}
