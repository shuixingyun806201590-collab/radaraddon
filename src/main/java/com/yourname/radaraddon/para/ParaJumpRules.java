package com.yourname.radaraddon.para;

/**
 * PA-2 (card 3.1): the numbers of a drop, pure (offline tests through javac, {@code tools/ai/para/test_para_jump.py}).
 * <ul>
 * <li>{@link #redLead}: how long before the zone the red light must come on so every jumper is up and queued at the door
 * when the plane gets there (review 8.1 M3: one stands up every {@link #STAND_GAP_SEC}).</li>
 * <li>{@link #eta}: seconds until the plane's ground track enters a drop zone - the ray along the ground speed against the
 * zone's circle; never (+inf) when it misses, flies away, or stands (M3).</li>
 * <li>{@link #MIN_ALT}: the lowest sill height that still opens a static-line canopy in time, with room for higher ground
 * outside the zone (M4; tools/ai/para/pa2_exit_numbers.txt).</li>
 * <li>{@link #inFlight}: the plane is flying - nobody is set down outside the cabin (review 8.1 B1).</li>
 * </ul>
 * Top-level.
 */
public final class ParaJumpRules {
    private ParaJumpRules() {}

    /** From the red light to the first one standing (s). */
    public static final double STAND_SEC = 1.0;
    /** One stands up every 10 ticks. */
    public static final double STAND_GAP_SEC = 0.5;
    /** Waiting behind the carrier ahead (K7) on the way to the door (s). */
    public static final double K7_SLACK = 1.5;
    /** Margin on top (s). */
    public static final double MARGIN_SEC = 2.0;
    /**
     * Sill height above the ground (blocks): armed on the 9th tick out of the door, 2.7 sunk and 0.65 a tick falling, the
     * pack must open no lower than safeHeight(0.65) = 18.5 -> 21.2, plus 15 for ground rising outside the zone (D-A10)
     * -> 36.2, rounded up.
     */
    public static final double MIN_ALT = 40;
    /** A jumper leaves every this many ticks. */
    public static final int JUMP_GAP = 20;
    /** Held (no green) this many ticked ticks -> the ones still aboard go back to a seat. */
    public static final long RED_TIMEOUT = 1200;
    /** Hook-up refusals at the door before that jumper goes back to a seat. */
    public static final int HOOK_RETRY = 3;
    /** Below this ground speed (m/s) the plane is taken as standing: never enters a zone. */
    public static final double STILL_MS = 0.5;
    /** Flying: faster than this (m/s) or the sill higher than {@link #GROUNDED_SILL} above the ground. */
    public static final double FLIGHT_MS = 1.0, GROUNDED_SILL = 3.0;

    /**
     * PA-3 container 11-18: a jumper is put this many ticks of the aircraft's own travel out of the door (along the door's
     * way out), at most {@link #EXIT_CLEAR_MAX} blocks. One cell out (0.2 clear of the hull) with the aircraft's speed was
     * not enough: the ship's travel between two server ticks jitters (1.0-2.0 blocks at 30 m/s, 0 on a catch-up tick) while
     * he moves his steady speed, and a slow tick or two put him back through a tail door onto the floor.
     */
    public static final double EXIT_CLEAR_TICKS = 2.0, EXIT_CLEAR_MAX = 4.0;

    /**
     * PA-3 container 11-18 (K4): a jumper out of the door whose static line went with the plane (cable gone before the pack
     * armed: PC-7 lets him off the line, nothing opens it) fell 70 blocks. Out of the door, in the air, on no line, not
     * armed, under no canopy for this many ticks running: his pack is pulled now.
     */
    public static final int LOOSE_TICKS = 3;

    public static boolean pullLoose(boolean underCanopy, boolean onGround, boolean inWater, boolean hooked, boolean armed, int looseTicks) {
        return !underCanopy && !onGround && !inWater && !hooked && !armed && looseTicks >= LOOSE_TICKS;
    }

    /** Blocks beyond the outside cell to put a jumper, the aircraft at {@code speedPerTick} blocks a tick. */
    public static double exitClear(double speedPerTick) {
        if (!(speedPerTick > 0) || !Double.isFinite(speedPerTick)) return 0;
        return Math.min(EXIT_CLEAR_MAX, EXIT_CLEAR_TICKS * speedPerTick);
    }

    /**
     * PA-3 code review 8.4 M1: through a side door the push stays inside what {@code ParaDoors.clearBehind} swept for that door
     * (the outside cell and one more column out): pushed further (3-4 at 30-40 m/s) he could drift aft into a wing or tailplane
     * the sweep never looked at.
     */
    public static final double SIDE_EXIT_MAX = 1.0;

    /** A door opening across the flight (its way out square to the aft direction); no flight (aft 0, 0): not a side door. */
    public static boolean sideDoor(int doorDx, int doorDz, int aftX, int aftZ) {
        return (doorDx != 0 || doorDz != 0) && (aftX != 0 || aftZ != 0) && doorDx * aftX + doorDz * aftZ == 0;
    }

    /** {@link #exitClear}, capped at {@link #SIDE_EXIT_MAX} through a side door. */
    public static double exitPush(double speedPerTick, boolean sideDoor) {
        double k = exitClear(speedPerTick);
        return sideDoor ? Math.min(k, SIDE_EXIT_MAX) : k;
    }

    /** Seconds from the red light until the last of {@code n} jumpers is queued ({@code lastRouteSec}: his walk). */
    public static double redLead(int n, double lastRouteSec) {
        int k = Math.max(1, n);
        double walk = Double.isFinite(lastRouteSec) ? Math.max(0, lastRouteSec) : 0;
        return STAND_SEC + (k - 1) * STAND_GAP_SEC + walk + K7_SLACK + MARGIN_SEC;
    }

    /**
     * Seconds until the plane at (px, pz) moving (vx, vz) m/s enters the circle (cx, cz, r): 0 inside it; +inf if standing,
     * moving away or passing outside it (a tangent does not count).
     */
    public static double eta(double px, double pz, double vx, double vz, double cx, double cz, double r) {
        if (!(r > 0) || !finite(px, pz, vx, vz) || !finite(cx, cz, r, 0)) return Double.POSITIVE_INFINITY;
        double dx = px - cx, dz = pz - cz;
        double c = dx * dx + dz * dz - r * r;
        if (c <= 0) return 0;
        double a = vx * vx + vz * vz;
        if (Math.sqrt(a) < STILL_MS) return Double.POSITIVE_INFINITY;
        double b = 2 * (dx * vx + dz * vz);
        double disc = b * b - 4 * a * c;
        if (disc <= 0) return Double.POSITIVE_INFINITY;                     // misses, or only grazes it
        double t = (-b - Math.sqrt(disc)) / (2 * a);
        return t > 0 ? t : Double.POSITIVE_INFINITY;                         // both crossings behind: flying away
    }

    /** Red now (R12): the plane reaches the zone within the time the stick needs to get up and queue (or is in it). */
    public static boolean redNow(double eta, double lead) {
        return eta <= lead;
    }

    /** Seconds the ground track stays inside the circle once in (its chord over the ground speed); 0 if it misses. */
    public static double chordSec(double px, double pz, double vx, double vz, double cx, double cz, double r) {
        if (!(r > 0) || !finite(px, pz, vx, vz) || !finite(cx, cz, r, 0)) return 0;
        double a = vx * vx + vz * vz;
        if (Math.sqrt(a) < STILL_MS) return Double.POSITIVE_INFINITY;
        double dx = px - cx, dz = pz - cz;
        double b = 2 * (dx * vx + dz * vz), c = dx * dx + dz * dz - r * r;
        double disc = b * b - 4 * a * c;
        if (disc <= 0) return 0;
        double s = Math.sqrt(disc), t0 = (-b - s) / (2 * a), t1 = (-b + s) / (2 * a);
        return Math.max(0, t1 - Math.max(0, t0));
    }

    /** How many of {@code n} jump inside the zone in {@code chordSec} at one a {@link #JUMP_GAP}. */
    public static int fits(int n, double chordSec) {
        if (n <= 0) return 0;
        if (!(chordSec > 0)) return 0;
        if (Double.isInfinite(chordSec)) return n;
        int k = 1 + (int) Math.floor(chordSec / (JUMP_GAP / 20.0) + 1e-9);
        return Math.min(n, k);
    }

    /** The plane is flying (review 8.1 B1): never set anybody down outside the cabin. Unknown height counts as flying. */
    public static boolean inFlight(double speedMs, double sillAboveGround) {
        if (!Double.isFinite(speedMs) || speedMs > FLIGHT_MS) return true;
        return !(sillAboveGround <= GROUNDED_SILL);
    }

    /** Green may come (on top of being in the zone): high enough, the ground under the plane known. */
    public static boolean highEnough(double sillAboveGround) {
        return Double.isFinite(sillAboveGround) && sillAboveGround >= MIN_ALT;
    }

    private static boolean finite(double a, double b, double c, double d) {
        return Double.isFinite(a) && Double.isFinite(b) && Double.isFinite(c) && Double.isFinite(d);
    }
}
