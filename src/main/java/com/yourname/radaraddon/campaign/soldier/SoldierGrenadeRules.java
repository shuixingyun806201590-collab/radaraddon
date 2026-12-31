package com.yourname.radaraddon.campaign.soldier;

/** Small geometric/temporal rules shared by the actual planner and behavior checks. Distances are game blocks. */
public final class SoldierGrenadeRules {
    public static final double MIN_RANGE = 8, MAX_RANGE = 28, FRIEND_SAFE = 8, LAND_TOLERANCE = 2.5;
    public static final int MEMORY = 60, CHECK_INTERVAL = 20, MAX_BODIES = 96;
    private SoldierGrenadeRules() {}

    public static boolean range(double horizontal, double height) {
        return Double.isFinite(horizontal) && Double.isFinite(height) && horizontal >= MIN_RANGE
                && horizontal <= MAX_RANGE && Math.abs(height) <= 8;
    }

    public static boolean bundleRange(double distance,boolean reloading){
        return distance>=4 && distance<=(reloading?20:18);
    }

    static boolean hostileHull(int side,int armorSide){
        return side==SoldierSide.FRIENDLY && armorSide==-1 || side==SoldierSide.ENEMY && armorSide==1;
    }

    public static boolean fresh(long now, long observed) {
        return observed >= 0 && now >= observed && now - observed <= MEMORY;
    }

    /** Squared distance from P to segment A..B, including stationary bodies. */
    public static double segmentDistanceSq(double px, double py, double pz,
                                           double ax, double ay, double az, double bx, double by, double bz) {
        double dx = bx - ax, dy = by - ay, dz = bz - az, length = dx * dx + dy * dy + dz * dz;
        double t = length > 1e-12 ? Math.max(0, Math.min(1,
                ((px - ax) * dx + (py - ay) * dy + (pz - az) * dz) / length)) : 0;
        double x = px - ax - t * dx, y = py - ay - t * dy, z = pz - az - t * dz;
        return x * x + y * y + z * z;
    }
}
