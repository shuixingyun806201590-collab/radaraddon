package com.yourname.radaraddon.world;

/** Vertical range of the vanilla 1.20.1 BlockCollisions cursor, including protruding neighbours. */
public final class RiderSupportHeight {
    private RiderSupportHeight() {}

    public static boolean outside(double minY, double maxY, int minBuildHeight, int maxBuildHeight) {
        if (!(minY <= maxY) || minBuildHeight >= maxBuildHeight) return false;
        double first = Math.floor(minY - 1.0e-7) - 1.0;
        double last = Math.floor(maxY + 1.0e-7) + 1.0;
        // The original iterator uses int coordinates. Leave invalid boxes or overflow to its caller.
        return first > Integer.MIN_VALUE && last < Integer.MAX_VALUE
                && (last < minBuildHeight || first >= maxBuildHeight);
    }
}
