package com.yourname.radaraddon.vessel;

public final class VesselRange {
    private VesselRange() {}
    public static boolean expired(long now,long lastLeaseMs,boolean locallyKnown) {
        return !locallyKnown && now-lastLeaseMs>8000;
    }
    public static boolean renewed(long id,long[] active) {
        for (long present:active) if (present==id) return true;
        return false;
    }
    public static boolean active(boolean was, double distance, int quality, int start, int end) {
        return quality > 0 && distance <= end && (was ? distance >= Math.max(64,start-48) : distance > start);
    }
    public static int step(double distance, int quality, int start) {
        double extra = (distance - start) / (quality == 1 ? .55 : quality == 3 ? 1.8 : 1);
        return extra < 320 ? 1 : extra < 1200 ? 2 : 4;
    }
}
