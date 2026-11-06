package com.yourname.radaraddon.cannon.lance;

/**
 * User 11-06: "光矛的伤害在处于VS移动状态时表现有点拉跨 ... 如果是在移动的话也根本造不成什么伤害". Block damage is a dose per hit
 * (every BLOCK_PERIOD ticks) on the cell the beam meets; CBC keeps it per block and heals it over time. On a still target every hit
 * lands on one cell and red burns a locometal layer in ~1.5 s; when the target (or the lance's own ship) moves, the beam slides one or
 * two blocks between hits, every cell gets one hit's worth, nothing breaks and the damage heals away.
 * <p>
 * The burn spot now follows the beam: when a hit lands on a cell next to the last one (same ship / terrain, at most SLIDE blocks
 * off, within GAP ticks) and the step is sideways rather than deeper along the beam, the dose that cell gets carries the burn the
 * last cell had built up, capped at CARRY_HITS hits' worth (the same few hits a still target needs). Same cell: unchanged (the still
 * calibration holds). Deeper cell (burned through, the next layer behind): starts fresh, so a breach never chains through the hull.
 * Pure Java, no Minecraft types (offline tests). One per lance (LanceRuntime). Server thread.
 */
public final class LanceBurn {
    /** Cells (Chebyshev, in the hit's own block grid: ship storage cells or world) a slide may jump between two hits. */
    public static final int SLIDE = 3;
    /** Ticks without a hit after which the burn is lost (beam off the target, retargeted). */
    public static final long GAP = 12;
    /** Carry cap in hits of the current dose: 1.5 s of hits (BLOCK_PERIOD 1 = 20 a second), what a still red beam needs per locometal
     *  layer, so a beam sliding across a moving hull burns about as fast as on a still one. */
    public static final double CARRY_HITS = 30.0;
    /** A step whose share along the beam is at least this is "deeper" (burned through), not a slide. */
    public static final double DEEPER = 0.7;

    private long ship = Long.MIN_VALUE;
    private int x, y, z;
    private long tick = Long.MIN_VALUE;
    private double onCell;

    /**
     * Dose to put on cell (cx, cy, cz) of grid {@code shipId} (0 = world) for this hit of {@code hitDose}; (dx, dy, dz) is the beam
     * direction in that grid (unit or not).
     */
    public double dose(long shipId, int cx, int cy, int cz, double dx, double dy, double dz, long now, double hitDose) {
        if (!(hitDose > 0) || !Double.isFinite(hitDose)) return 0;
        boolean fresh = shipId != ship || tick == Long.MIN_VALUE || now - tick > GAP || now < tick;
        int ox = cx - x, oy = cy - y, oz = cz - z;
        long cheb = Math.max(Math.abs((long) ox), Math.max(Math.abs((long) oy), Math.abs((long) oz)));
        double out;
        if (!fresh && cheb == 0) {
            out = hitDose;
            onCell += hitDose;
        } else if (!fresh && cheb <= SLIDE && !deeper(ox, oy, oz, dx, dy, dz)) {
            double carry = Math.min(onCell, CARRY_HITS * hitDose);
            out = hitDose + carry;
            onCell = out;
        } else {
            out = hitDose;
            onCell = hitDose;
        }
        ship = shipId;
        x = cx;
        y = cy;
        z = cz;
        tick = now;
        return out;
    }

    static boolean deeper(int ox, int oy, int oz, double dx, double dy, double dz) {
        double ol = Math.sqrt((double) ox * ox + (double) oy * oy + (double) oz * oz);
        double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(ol > 0) || !(dl > 0)) return false;
        return (ox * dx + oy * dy + oz * dz) / (ol * dl) >= DEEPER;
    }

    public void reset() {
        tick = Long.MIN_VALUE;
        onCell = 0;
    }
}
