package com.yourname.radaraddon.client.observer;

/** Pure input/clearance math shared with the production camera regression harness. */
public final class ObserverCameraMath {
    public static final double MAX_PITCH = 88;
    private ObserverCameraMath() {}

    /** Limit the actual requested pitch, not an accumulator behind the limit. */
    public static double pitchOffset(double base, double offset, double delta) {
        if (!Double.isFinite(base)) base = 0;
        if (!Double.isFinite(offset)) offset = 0;
        if (!Double.isFinite(delta)) delta = 0;
        return Math.max(-MAX_PITCH, Math.min(MAX_PITCH, base + offset + delta)) - base;
    }

    /** Strictly outside both min-inclusive and max-exclusive AABB faces, including world-coordinate rounding. */
    public static double exteriorScale(double x, double y, double z, double halfX, double halfY, double halfZ, double margin) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Double.isFinite(halfX) || !Double.isFinite(halfY) || !Double.isFinite(halfZ)
                || !Double.isFinite(margin) || halfX < 0 || halfY < 0 || halfZ < 0 || margin < 0) return Double.NaN;
        if (Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) < 1e-12) return Double.NaN;
        double epsilon = Math.max(.001, Math.max(halfX, Math.max(halfY, halfZ)) * 1e-9);
        double factor = Math.min(x == 0 ? Double.POSITIVE_INFINITY : (halfX + margin + epsilon) / Math.abs(x),
                Math.min(y == 0 ? Double.POSITIVE_INFINITY : (halfY + margin + epsilon) / Math.abs(y),
                        z == 0 ? Double.POSITIVE_INFINITY : (halfZ + margin + epsilon) / Math.abs(z)));
        return Math.max(1, factor);
    }
}
