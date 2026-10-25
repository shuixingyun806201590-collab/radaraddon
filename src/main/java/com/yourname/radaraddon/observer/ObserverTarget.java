package com.yourname.radaraddon.observer;

/** Immutable server roster metadata; coordinates are world coordinates, dimensions are hull-local half extents. */
public record ObserverTarget(long shipId, String name, double x, double y, double z,
                             double halfWidth, double halfHeight, double halfLength, int facing) {
    public static final int MAX_NAME = 64;

    public boolean valid() {
        return shipId > 0 && name != null && name.length() <= MAX_NAME
                && finite(x, y, z) && Math.abs(x) < 30_000_000 && Math.abs(y) < 30_000_000 && Math.abs(z) < 30_000_000
                && positive(halfWidth) && positive(halfHeight) && positive(halfLength)
                && facing >= 0 && facing < 6;
    }

    public static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    private static boolean positive(double n) { return Double.isFinite(n) && n > 0; }
}
