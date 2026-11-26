package com.yourname.radaraddon.dhground.client;

/** High-altitude visual atmosphere. Artistic radius is independent of altitude. */
final class DhGroundHighAir {
    private static final boolean DISABLED = Boolean.getBoolean("radar.farmesh.noHighAir");
    private DhGroundHighAir() {}
    static float weight(double height) {
        if (DISABLED || !Double.isFinite(height)) return 0f;
        return (float) smooth(2500, 12000, height);
    }
    static float skyWeight(double height) {
        if (DISABLED || !Double.isFinite(height)) return 0f;
        return (float) smooth(2500, 8000, height);
    }
    static double smooth(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x-a)/(b-a)));
        return t*t*(3-2*t);
    }
    static float dryDay(double angle, float dry) {
        return (float) smooth(0.12, 0.50, Math.cos(angle)) * Math.max(0f, Math.min(1f, dry));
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
    static float sunKeep(double dot, float day, double above) {
        return 1f - day * (float) (smooth(0.94, 0.975, dot) * smooth(0, 0.05, above));
    }
    static float[] skyRow(double height, double elevation, double dip, float[] fog, float strength, float dryDay) {
        double above = Math.toDegrees(elevation+dip);
        float day = dryDay * (float) smooth(0.18, 0.60, 0.2126*fog[0]+0.7152*fog[1]+0.0722*fog[2]);
        float high = (float) smooth(4000, 35000, height);
        float rise = (float) smooth(0, 32-17*high, above);
        float[] upper = {0.12f-0.112f*high, 0.34f-0.318f*high, 0.68f-0.61f*high};
        float[] c = new float[4];
        for(int i=0;i<3;i++) c[i]=fog[i]+(upper[i]-fog[i])*rise*day;
        // Preserve upper night sky; fill the old disk/sky division below.
        float skySide=(float)smooth(0, 13, above);
        c[3]=strength*(1-skySide+skySide*day*0.96f);
        return c;
    }
}
