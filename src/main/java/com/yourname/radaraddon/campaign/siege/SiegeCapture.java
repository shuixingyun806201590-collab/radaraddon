package com.yourname.radaraddon.campaign.siege;

/**
 * Sector capture progress is driven by the headcount advantage.
 * Progress v runs from -1 (held by the enemy) to +1 (held by the players); the holder changes only at the ends, and a sector
 * pulled past 0 is neutral. Counted each step inside the capture circle: p players, e enemy ground units (AI vehicles, later
 * infantry). Pure Java, top-level.
 */
public final class SiegeCapture {
    public static final int FOE = -1, NEUTRAL = 0, OURS = 1;
    /** Status for the HUD. */
    public static final int IDLE = 0, CAPTURING = 1, CONTESTED = 2, BLOCKED = 3, LOSING = 4;
    /** At this enemy count, ties and deficits show the blocked warning. */
    public static final int BLOCK = 5;
    /** One player: enemy-held to neutral in 30 s, neutral to held in 30 s more. */
    public static final double BASE = 1.0 / 30.0;
    /** The capital's square is slower. */
    public static final double CAPITAL_SQUARE = 0.67;
    /** Speed-up per extra head of advantage and its cap. */
    public static final double PER_HEAD = 0.5, MAX_MULT = 2.5;

    public double v = 0;
    public int holder = NEUTRAL;
    public int status = IDLE;

    /** Advantage of d heads (d >= 1) as a multiple of the base rate. */
    public static double mult(int d) {
        return Math.min(1 + PER_HEAD * (d - 1), MAX_MULT);
    }

    /**
     * Advances the sector by dt seconds with p players and e enemy units inside; base is {@link #BASE} times the sector's factor.
     * Returns +1 when the players took it this step, -1 when the enemy took it back, 0 otherwise.
     */
    public int step(int p, int e, double base, double dt) {
        double dv = 0;
        if (p > 0 && e >= BLOCK && p <= e) {
            status = BLOCKED;
            if (e > p) dv = -base * mult(e - p);
        } else if (p > e) {
            status = CAPTURING;
            dv = base * mult(p - e);
        } else if (p > 0 && p == e) {
            status = CONTESTED;
        } else if (e > p) {
            dv = -base * mult(e - p);
            status = holder == FOE && v <= -1 ? IDLE : LOSING;
        } else {
            status = IDLE;
        }
        if (status == CAPTURING && holder == OURS && v >= 1) status = IDLE;
        double before = v;
        v = Math.max(-1, Math.min(1, v + dv * dt));
        if (Math.abs(v) < 1e-9) v = 0;
        if (Math.abs(v) > 1 - 1e-9) v = Math.copySign(1, v);
        int took = 0;
        if (holder == FOE && before < 0 && v >= 0) holder = NEUTRAL;
        if (holder == OURS && before > 0 && v <= 0) holder = NEUTRAL;
        if (v >= 1 && holder != OURS) { holder = OURS; took = 1; }
        if (v <= -1 && holder != FOE) { holder = FOE; took = -1; }
        return took;
    }
}
