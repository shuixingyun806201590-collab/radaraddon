package com.yourname.radaraddon.worldgen.continent;

/** A graded centre line. Rail flyovers keep the lower alignment intact at junctions. */
public record TrunkSegment(int x0, int z0, int x1, int z1, int y0, int y1, int station,
                           boolean rail, TrunkBridgeSpan span, int tier) {
    public static final int HIGHWAY=1, NATIONAL=2, RURAL=3, RAIL=4;

    public TrunkSegment(int x0,int z0,int x1,int z1,int y0,int y1,int station,boolean rail,TrunkBridgeSpan span) {
        this(x0,z0,x1,z1,y0,y1,station,rail,span,0);
    }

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

    public int half() { return span != null ? span.deckHalfWidth() : switch(tier) {
        case HIGHWAY -> 7;
        case RURAL -> 4;
        case RAIL -> 4;
        default -> rail ? 3 : 5;
    }; }
    public boolean rural() { return tier == RURAL && !rail && span == null; }

    /** Include the rounded end caps at turns in the shoulder, not in the crown. */
    public int ruralSide(int x,int z) { return (int)Math.round(Math.sqrt(distance2(x,z))); }
    public int extent() { return span != null ? span.halfWidth() : half(); }
    /** Keep the pavement extent separate from the masonry reserved beside it. */
    public int footprint() { return span != null ? extent() : half()+3; }
    public int coverLimit() { return rail ? 16 : 21; }
    public int top() { return span != null ? span.topY() : Math.max(y0,y1) + (rail ? 15 : 18); }
}
