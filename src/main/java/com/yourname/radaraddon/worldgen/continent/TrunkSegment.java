package com.yourname.radaraddon.worldgen.continent;

/** A graded centre line. Rail flyovers keep the lower alignment intact at junctions. */
public record TrunkSegment(int x0, int z0, int x1, int z1, int y0, int y1, int station,
                           boolean rail, TrunkBridgeSpan span) {
    public double projection(double x, double z) {
        double dx = x1-x0, dz = z1-z0;
        return Math.max(0, Math.min(1, ((x-x0)*dx+(z-z0)*dz)/(dx*dx+dz*dz)));
    }

    public double distance2(double x, double z) {
        double t = projection(x,z);
        double a = x-x0-(x1-x0)*t, b = z-z0-(z1-z0)*t;
        return a*a+b*b;
    }

    public int height(double x, double z) {
        return (int)Math.round(y0+(y1-y0)*projection(x,z));
    }

    public int half() { return span != null ? span.deckHalfWidth() : rail ? 3 : 5; }
    public int extent() { return span != null ? span.halfWidth() : half(); }
    public int top() { return span != null ? span.topY() : Math.max(y0,y1) + (rail ? 8 : 1); }
}
