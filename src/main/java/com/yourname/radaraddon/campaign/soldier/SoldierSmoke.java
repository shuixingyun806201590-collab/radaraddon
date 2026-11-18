package com.yourname.radaraddon.campaign.soldier;

import java.util.function.DoubleSupplier;

/**
 * SOLDIER-4B1 (PL-022 #10): smoke for the soldiers. Smoke blocks a soldier's sight like the tanks' (TV channel, transmission
 * under {@link #BLOCK}); a squad whose member is about to bound over {@link #OPEN_RUN}+ open cells while it watches an enemy
 * throws one smoke round between the bound and that enemy (at most one per {@link #SQUAD_GAP} ticks). Pure Java, top-level.
 */
public final class SoldierSmoke {
    public static final double BLOCK = 0.1;
    public static final int OPEN_RUN = 8;
    public static final double THROW_MAX = 20;
    public static final int SQUAD_GAP = 1200;
    public static final double SCREEN = 5;
    /** The bounder's enemy within this of the smoke spot (a cap: the spot is between the two, rifles reach 72). */
    public static final double WATCH = 64;
    public static final double PITCH = 35;
    public static final double SPEED_MAX = 1.2;
    /** Ticks into THROW the round leaves the hand; a throw not made within THROW_TIMEOUT ticks is dropped. */
    public static final int RELEASE = 6, THROW_TIMEOUT = 40;
    /** lob: the landing spot must be within this of the asked distance. */
    static final double LAND_TOLERANCE = 0.3;

    private SoldierSmoke() {}

    public static boolean blocks(double transmission) {
        return transmission < BLOCK;
    }

    /** Seen: a clear ray and smoke that lets it through. The smoke field is asked only for a clear ray. */
    public static boolean sees(boolean clear, DoubleSupplier transmission) {
        if (!clear) return false;
        return !blocks(transmission.getAsDouble());
    }

    /**
     * Open cells (sky above) on the run from (x0, z0) to (x1, z1), Bresenham, the start cell out and the end cell in. Each cell's
     * floor is looked for at y0 - 1 .. y0 + 1 (the first standable); a cell with none counts as not open.
     */
    public static int openRun(SoldierGround g, int x0, int y0, int z0, int x1, int z1) {
        int dx = Math.abs(x1 - x0), dz = Math.abs(z1 - z0), sx = x0 < x1 ? 1 : -1, sz = z0 < z1 ? 1 : -1;
        int err = dx - dz, x = x0, z = z0, open = 0;
        while (x != x1 || z != z1) {
            int e2 = 2 * err;
            if (e2 > -dz) { err -= dz; x += sx; }
            if (e2 < dx) { err += dx; z += sz; }
            for (int oy = -1; oy <= 1; oy++) {
                int y = y0 + oy;
                if (!g.standable(x, y, z)) continue;
                if (g.open(x, y, z)) open++;
                break;
            }
        }
        return open;
    }

    /** Where the smoke goes: the middle of the bound P -> T moved SCREEN toward the enemy E (half way to E when closer). */
    public static double[] screenPoint(double px, double pz, double tx, double tz, double ex, double ez) {
        double mx = (px + tx) / 2, mz = (pz + tz) / 2, dx = ex - mx, dz = ez - mz, d = Math.hypot(dx, dz);
        if (d < SCREEN) return new double[]{(mx + ex) / 2, (mz + ez) / 2};
        return new double[]{mx + dx / d * SCREEN, mz + dz / d * SCREEN};
    }

    /** Throw: a long open run, the bounder's enemy watching that spot, the thrower in reach, the squad's last smoke long ago. */
    public static boolean want(int openRun, double enemyToScreen, double throwerToScreen, long sinceLast) {
        return openRun >= OPEN_RUN && enemyToScreen <= WATCH && throwerToScreen <= THROW_MAX && sinceLast >= SQUAD_GAP;
    }

    /**
     * A lob at PITCH degrees over horizontal distance dx to a spot dy higher: {speed, flight ticks}, or null (faster than
     * SPEED_MAX, or the spot cannot be reached on the way down). Vanilla arrow steps: position += v; v *= 0.99; v.y -= 0.05.
     * The landing is where the round first crosses dy going down, between the two ticks around it (linear).
     */
    public static double[] lob(double dx, double dy) {
        if (!(dx > 0) || !Double.isFinite(dy)) return null;
        double prev = 0.05;
        for (double v = 0.05; v <= SPEED_MAX + 1e-9; v += 0.01) {
            double[] at = land(v, dy);
            if (at != null && at[0] >= dx) {
                double lo = prev, hi = v;
                for (int i = 0; i < 30; i++) {
                    double m = (lo + hi) / 2;
                    double[] r = land(m, dy);
                    if (r == null || r[0] < dx) lo = m; else hi = m;
                }
                double[] r = land(hi, dy);
                if (r == null || Math.abs(r[0] - dx) > LAND_TOLERANCE) return null;
                return new double[]{hi, r[1]};
            }
            prev = v;
        }
        return null;
    }

    /** {horizontal distance, ticks} where a round thrown at speed v first crosses height dy going down, or null. */
    static double[] land(double v, double dy) {
        double a = Math.toRadians(PITCH), x = 0, y = 0, vx = v * Math.cos(a), vy = v * Math.sin(a);
        for (int t = 1; t <= 400; t++) {
            double px = x, py = y;
            x += vx;
            y += vy;
            vx *= 0.99;
            vy = vy * 0.99 - 0.05;
            if (py > dy && y <= dy) {
                double f = (py - dy) / (py - y);
                return new double[]{px + f * (x - px), t - 1 + f};
            }
            if (y < dy && y < py) return null;   // falling and already under dy: it never got up there
        }
        return null;
    }
}
