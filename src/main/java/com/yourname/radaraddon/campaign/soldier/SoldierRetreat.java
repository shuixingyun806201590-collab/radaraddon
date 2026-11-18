package com.yourname.radaraddon.campaign.soldier;

import java.util.function.IntPredicate;

/**
 * SOLDIER-4B1 (PL-022 #10): a squad that has lost more than half its men in a fight falls back about {@link #DIST} blocks away
 * from the threat, bounding, and holds there {@link #HOLD} ticks before it goes back to its objective. Once per squad. Pure Java,
 * top-level.
 */
public final class SoldierRetreat {
    public static final double DIST = 24, HALF = 12, ARRIVE = 6;
    public static final int HOLD = 600, MAX_RUN = 600, CONTACT_WINDOW = 200;
    private static final int[] ANGLES = {0, 30, -30, 60, -60};

    private SoldierRetreat() {}

    /** Fall back: a squad of 3+, more than half of it down, in a fight lately, not fallen back yet. */
    public static boolean trigger(int alive, int size, long sinceContact, boolean done) {
        return size >= 3 && alive * 2 < size && sinceContact <= CONTACT_WINDOW && !done;
    }

    /**
     * Points to fall back to from the squad's centre (cx, cz), away from the threat (tx, tz): DIST straight back, then +-30, +-60
     * degrees, then the same five at HALF. The threat on the centre: away along +x.
     */
    public static double[][] candidates(double cx, double cz, double tx, double tz) {
        double dx = cx - tx, dz = cz - tz, d = Math.hypot(dx, dz);
        if (d < 1e-6) { dx = 1; dz = 0; } else { dx /= d; dz /= d; }
        double[][] out = new double[ANGLES.length * 2][];
        int i = 0;
        for (double r : new double[]{DIST, HALF}) {
            for (int deg : ANGLES) {
                double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a);
                out[i++] = new double[]{cx + (dx * c - dz * s) * r, cz + (dx * s + dz * c) * r};
            }
        }
        return out;
    }

    /**
     * The threat to fall back from: the trade spot when it is the real killer's (tradeKnown), else the latest own sighting
     * (seen[i] = {x, z} or null, at seenAt[i]); null when there is none.
     */
    public static double[] threat(boolean tradeKnown, double tradeX, double tradeZ, double[][] seen, long[] seenAt) {
        if (tradeKnown) return new double[]{tradeX, tradeZ};
        double[] best = null;
        long at = Long.MIN_VALUE;
        for (int i = 0; i < seen.length; i++) if (seen[i] != null && seenAt[i] > at) { at = seenAt[i]; best = seen[i]; }
        return best;
    }

    public static final int TACTIC_NONE = 0, TACTIC_KEEP = 1, TACTIC_BACK = 2, TACTIC_FORWARD = 3;

    /**
     * Where a soldier's next bound goes (SoldierBrainGoal.nextTactic): a bound on its way keeps its spot; falling back (on the way
     * only - not while holding): away from the threat, every kind; otherwise SOLDIER-2's rule (riflemen and marksmen only).
     */
    public static int tacticMode(boolean advancing, boolean hasTactic, boolean retreating, boolean gunnerOrLauncher) {
        if (advancing && hasTactic) return TACTIC_KEEP;
        if (retreating) return TACTIC_BACK;
        return gunnerOrLauncher ? TACTIC_NONE : TACTIC_FORWARD;
    }

    /** The trade spot counts as the threat only when it is the real killer's and from this fight (not an old death). */
    public static boolean tradeFresh(boolean tradeKnown, long sinceTrade) {
        return tradeKnown && sinceTrade >= 0 && sinceTrade <= CONTACT_WINDOW;
    }

    /** The first candidate ok takes, or -1. */
    public static int choose(double[][] cands, IntPredicate ok) {
        for (int i = 0; i < cands.length; i++) if (ok.test(i)) return i;
        return -1;
    }

    /** The run is over: the squad is there, or it has run long enough. */
    public static boolean over(long since, double centroidToPoint) {
        return centroidToPoint <= ARRIVE || since >= MAX_RUN;
    }
}
