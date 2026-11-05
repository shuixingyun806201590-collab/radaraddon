package com.yourname.radaraddon.aps;

/**
 * Client-side fake CIWS rounds (user 11-04: CBC autocannon-style rounds, not entities, slight dispersion, ~3200 rounds/min).
 * Pure state, no Minecraft types: the block entity renderer advances it with render time (ticks, fractional) and the barrel
 * direction in the gun's own block frame, then draws each live round. Rounds leave at a fixed cadence while the gun fires, with a
 * small normal dispersion around the barrel, fly straight at {@link #SPEED} and die at the target distance (plus a little
 * overshoot) or {@link #MAX_RANGE}. Nothing here touches the world or decides hits. Top-level class.
 */
public final class CiwsTracerBurst {
    public static final double RPM = 3200.0;
    /** Ticks between rounds (0.375 at 3200 rounds per minute). */
    public static final double PERIOD = 1200.0 / RPM;
    /** Visual muzzle speed, blocks per tick. */
    public static final double SPEED = 28.0;
    /** One-sigma dispersion, radians (about a quarter degree: about 0.6 block at 150 blocks). */
    public static final double SPREAD = 0.0045;
    public static final double MAX_RANGE = 200.0, OVERSHOOT = 8.0;
    /** A pause longer than this (ticks) restarts the cadence instead of emitting a backlog. */
    public static final double RESUME_GAP = 3.0;
    public static final int CAP = 96;

    private final double[] birth = new double[CAP], dx = new double[CAP], dy = new double[CAP], dz = new double[CAP], life = new double[CAP];
    private int head, count;
    private double next = Double.NaN, lastShot = Double.NEGATIVE_INFINITY;
    private long seed;

    public CiwsTracerBurst(long seed) {
        this.seed = seed == 0 ? 0x9E3779B97F4A7C15L : seed;
    }

    /**
     * Advance to {@code now}: emit the rounds due while {@code firing} along barrel (bx, by, bz), drop rounds past their life.
     * {@code targetDist} <= 0 means unknown (rounds fly MAX_RANGE).
     */
    public void advance(double now, boolean firing, double bx, double by, double bz, double targetDist) {
        double bl = Math.sqrt(bx * bx + by * by + bz * bz);
        if (!firing || !(bl > 1e-9) || !Double.isFinite(now)) {
            next = Double.NaN;
        } else {
            bx /= bl; by /= bl; bz /= bl;
            if (Double.isNaN(next) || next < now - RESUME_GAP || next > now + 1) next = now;
            int guard = 0;
            while (next <= now && guard++ < 32) {
                emit(next, bx, by, bz, targetDist);
                lastShot = next;
                next += PERIOD;
            }
        }
        while (count > 0 && (now - birth[head]) * SPEED > life[head]) {
            head = (head + 1) % CAP;
            count--;
        }
    }

    private void emit(double t, double bx, double by, double bz, double targetDist) {
        // basis perpendicular to the barrel
        double ux, uy, uz;
        if (Math.abs(by) < 0.9) { ux = bz; uy = 0; uz = -bx; } else { ux = 0; uy = -bz; uz = by; }
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        double vx = by * uz - bz * uy, vy = bz * ux - bx * uz, vz = bx * uy - by * ux;
        double g1 = gauss() * SPREAD, g2 = gauss() * SPREAD;
        double x = bx + ux * g1 + vx * g2, y = by + uy * g1 + vy * g2, z = bz + uz * g1 + vz * g2;
        double l = Math.sqrt(x * x + y * y + z * z);
        int i = (head + count) % CAP;
        if (count == CAP) { head = (head + 1) % CAP; count--; }
        birth[i] = t;
        dx[i] = x / l; dy[i] = y / l; dz[i] = z / l;
        life[i] = targetDist > 0 ? Math.min(MAX_RANGE, targetDist + rand() * OVERSHOOT) : MAX_RANGE;
        count++;
    }

    private double rand() {
        seed ^= seed << 13; seed ^= seed >>> 7; seed ^= seed << 17;
        return ((seed >>> 11) & ((1L << 53) - 1)) / (double) (1L << 53);
    }

    /** Approximately normal (Irwin-Hall, 4 uniforms), mean 0, sigma 1. */
    private double gauss() {
        return (rand() + rand() + rand() + rand() - 2.0) * Math.sqrt(3.0);
    }

    public int size() { return count; }

    private int at(int i) { return (head + i) % CAP; }

    /** Distance flown by round i (0 = oldest) at {@code now}, blocks; never past its life. */
    public double travelled(int i, double now) {
        int k = at(i);
        return Math.max(0, Math.min(life[k], (now - birth[k]) * SPEED));
    }

    public double life(int i) { return life[at(i)]; }
    public double dirX(int i) { return dx[at(i)]; }
    public double dirY(int i) { return dy[at(i)]; }
    public double dirZ(int i) { return dz[at(i)]; }

    /** Ticks since the last round left the muzzle (muzzle flash). */
    public double sinceShot(double now) { return now - lastShot; }
}
