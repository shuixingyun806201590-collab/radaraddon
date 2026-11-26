package com.yourname.radaraddon.dhground.client;

/** High-altitude visual atmosphere and smoothly varying artistic radius. */
final class DhGroundHighAir {
    private static final boolean DISABLED = Boolean.getBoolean("radar.farmesh.noHighAir");
    private static final boolean LOW_RADIUS_RESTORE = !Boolean.getBoolean("radar.farmesh.opt.noLowRadiusRestore");
    private DhGroundHighAir() {}
    static float weight(double height) {
        if (DISABLED || !Double.isFinite(height)) return 0f;
        return (float) smooth(2500, 12000, height);
    }
    static float skyWeight(double height) {
        if (DISABLED || !Double.isFinite(height)) return 0f;
        return (float) smooth(2500, 8000, height);
    }
    // Restore the former default curvature at flight altitudes, while keeping
    // the configured large planet in the high-altitude atmosphere. Interpolate
    // inverse radius (the actual sag coefficient), not radius, to avoid a jump.
    // Explicit custom radii remain untouched; only the migrated defaults vary.
    static double visualRadius(double configured, double height) {
        if ((configured != 3000000.0 && configured != 5000000.0)
                || !LOW_RADIUS_RESTORE) return configured;
        if (!Double.isFinite(height)) return configured;
        double w = smooth(2000.0, 8000.0, height);
        return 1.0 / ((1.0-w)/300000.0 + w/configured);
    }
    static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x-a)/(b-a)));
        return t*t*(3-2*t);
    }
    static float dryDay(double angle, float dry) {
        return (float) smooth(0.12, 0.50, Math.cos(angle)) * Math.max(0f, Math.min(1f, dry));
    }
    // Conservative axial far bound: the square's diagonal, camera altitude
    // and curved terrain sag. The old projection is a lower bound.
    static double meshFarPlane(double reach, double height, double curve, double start, double high) {
        return meshFarPlane(reach,height,curve,start,high,16384.0);
    }
    // The outer ring includes entire tiles, not just their centres. A far
    // bound may not be blended below the actual geometry extent: clipping
    // a coarse triangle shows a square hole when the camera turns.
    static double meshFarPlane(double reach, double height, double curve, double start, double high, double tileMargin) {
        if (!(reach > 0) || !Double.isFinite(reach)) return 1024.0;
        double legacy = reach * 1.5;
        if (!Double.isFinite(height) || !Double.isFinite(curve) || !Double.isFinite(start) || !Double.isFinite(tileMargin)) return legacy;
        double corner = Math.sqrt(2.0) * reach + Math.max(0,tileMargin);
        double past = Math.max(0, corner - Math.max(0, start));
        double vertical = Math.max(0, height) + Math.max(0, curve)*past*past + 4096.0;
        double needed = Math.hypot(corner, vertical) * 1.025;
        return Math.max(legacy,needed);
    }
    // Only FarMesh's private terrain projection, never the game's camera.
    // Above 16 km normal terrain is far from the eye, so a larger near
    // plane reduces water/bed and inter-tier depth quantization. Fade the
    // change in, cap it, and keep the low-altitude projection unchanged.
    static double meshNearPlane(double height,double high,double far) {
        if(!Double.isFinite(height)||!Double.isFinite(high)||!Double.isFinite(far)
                ||height<=16000||high<=0||far<=160) return 16;
        double target=Math.max(16,Math.min(8192,Math.min(height/16,far/32)));
        return Math.min(target,16+(target-16)*smooth(16000,24000,height)*Math.min(1,high));
    }
    static double tangentDistance(double h, double r, double start) {
        if (!(h > 0) || !(r > 0) || !Double.isFinite(h) || !Double.isFinite(r)) return Math.max(0, start);
        return Math.hypot(Math.max(0, start), Math.sqrt(2*h*r));
    }
    static double tangentDip(double h, double r, double start) {
        if (!(h > 0) || !(r > 0)) return 0;
        double tangent = tangentDistance(h, r, start);
        double beyond = 2*h*r / Math.max(1e-9, tangent + Math.max(0, start));
        return Math.atan2(h + beyond*beyond/(2*r), tangent);
    }
}
