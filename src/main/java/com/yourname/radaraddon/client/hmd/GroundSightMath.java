package com.yourname.radaraddon.client.hmd;

final class GroundSightMath {
    private GroundSightMath() {}

    /** Cue only. Require a crossing along the actual horizontal flight path, including quantisation error. */
    static String release(double dx, double dz, double vx, double vz, double step) {
        double speed = Math.hypot(vx, vz);
        if (!(speed > .05)) return null;
        double along = (dx*vx + dz*vz) / speed, cross = (dx*vz - dz*vx) / speed;
        if (Math.abs(cross) > Math.max(6, step * .5)) return "CCRP ALIGN";
        if (Math.abs(along) <= Math.max(speed, step * .5)) return "CCRP NOW";
        if (along < 0) return "CCRP PAST";
        long ds = Math.round(along / speed * .5);
        return "CCRP " + ds/10 + "." + ds%10 + "s";
    }
}
