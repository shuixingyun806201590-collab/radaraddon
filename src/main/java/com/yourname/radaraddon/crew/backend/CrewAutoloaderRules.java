package com.yourname.radaraddon.crew.backend;

/**
 * CREW-L1 (PL-027, user 11-18 1–4): the T-72-style carousel autoloader's load cycle, pure (no Minecraft types; tested in
 * tools/ai/test_crew_rules.py on this class). One cycle ≈ 7 s: SELECT (the carousel turns the next round of the chosen kind
 * under the lift) → TO_ANGLE (the gun goes to the fixed loading angle) → LIFT → RAM_SHOT (projectile into the breech) →
 * RAM_CHARGE (cartridge) → RETURN (the gun is the gunner's again) → IDLE. Nothing leaves the carousel before its ram
 * succeeds, so an abort at any point loses or duplicates nothing; a bore with only the projectile in (a charge refused)
 * starts a charge-only cycle. Top-level.
 */
public final class CrewAutoloaderRules {
    private CrewAutoloaderRules() {}

    public static final int IDLE = 0, SELECT = 1, TO_ANGLE = 2, LIFT = 3, RAM_SHOT = 4, RAM_CHARGE = 5, RETURN = 6;
    /** Rounds the carousel holds: 22 projectile cells over 22 charge cells (T-72 AZ). */
    public static final int SLOTS = 22;
    /** Carousel turn per cell, lift, each ram, the hand-back (ticks); waiting for the loading angle gives up after ANGLE_MAX. */
    public static final int TICKS_PER_CELL = 2, LIFT_TICKS = 35, RAM_TICKS = 25, RETURN_TICKS = 20, ANGLE_MAX = 80;
    /** The loading angle (deg, the trunnion's own elevation), clamped into the gun's range; arrival tolerance (deg). */
    public static final double LOAD_ANGLE = 0.0, ANGLE_TOL = 0.5;

    /** Bore as the gun's port reads it (GroundTurretPort.BORE_*: empty / projectile only / ready / unknown breech). */
    public static final int BORE_EMPTY = 0, BORE_SHOT = 1, BORE_READY = 2, BORE_UNKNOWN = -1;

    /** What the block entity does this tick (besides moving the parts). */
    public static final int A_NONE = 0, A_RAM_SHOT = 1, A_RAM_CHARGE = 2, A_ABORT = 3, A_DONE = 4;

    /** The gun's elevation is the autoloader's (the gunner's pitch suppressed) in these phases; RETURN hands it back. */
    public static boolean holdsPitch(int phase) {
        return phase == TO_ANGLE || phase == LIFT || phase == RAM_SHOT || phase == RAM_CHARGE;
    }

    /** A cycle is running (the gunner's HUD: "autoloading"). */
    public static boolean busy(int phase) {
        return phase != IDLE;
    }

    /** The loading angle inside the gun's range [lo, hi] (non-finite limits ignored). */
    public static double loadAngle(double lo, double hi) {
        double a = LOAD_ANGLE;
        if (Double.isFinite(lo) && a < lo) a = lo;
        if (Double.isFinite(hi) && a > hi) a = hi;
        return a;
    }

    public static boolean atAngle(double pitch, double want, boolean elevating) {
        return !elevating && Double.isFinite(pitch) && Math.abs(pitch - want) <= ANGLE_TOL;
    }

    /** Cells the carousel turns (one way only) from {@code from} to {@code to}. */
    public static int cellsBetween(int from, int to) {
        return Math.floorMod(to - from, SLOTS);
    }

    /** The next cell at or after {@code from} (turning one way) whose round is wanted; -1: none. */
    public static int nextCell(boolean[] wanted, int from) {
        if (wanted == null) return -1;
        int n = Math.min(SLOTS, wanted.length);
        for (int k = 0; k < n; k++) {
            int c = Math.floorMod(from + k, n);
            if (wanted[c]) return c;
        }
        return -1;
    }

    /** Ticks SELECT takes to bring {@code cell} under the lift from {@code under}. */
    public static int selectTicks(int under, int cell) {
        return Math.max(1, cellsBetween(under, cell) * TICKS_PER_CELL);
    }

    /**
     * Whether a cycle may start now: the turret is up and the crew's (ok), the bore wants a projectile (empty, with a round
     * of the chosen kind and a charge aboard) or only the charge (projectile in, charge aboard). An unknown breech never.
     */
    public static boolean mayStart(boolean ok, int bore, boolean haveRound, boolean haveCharge) {
        if (!ok || !haveCharge) return false;
        if (bore == BORE_EMPTY) return haveRound;
        return bore == BORE_SHOT;
    }

    /** The first phase of a cycle for this bore: a full cycle starts by turning the carousel, a charge-only one goes to the angle. */
    public static int firstPhase(int bore) {
        return bore == BORE_SHOT ? TO_ANGLE : SELECT;
    }

    /**
     * One tick of a running cycle: {next phase, action}. {@code ticks} = ticks already spent in {@code phase};
     * {@code selectTicks} = how long SELECT takes this cycle; {@code ok} = turret up, crew's lease, not stowing; {@code atAngle} =
     * the gun is at the loading angle; {@code bore} = the bore now; {@code rammed} = the last ram's insert was taken (only read
     * on the tick after an A_RAM_*). Abort leaves every round in its cell.
     */
    public static int[] step(int phase, int ticks, int selectTicks, boolean ok, boolean atAngle, int bore, boolean rammed) {
        if (phase == IDLE) return new int[]{IDLE, A_NONE};
        if (!ok) return new int[]{IDLE, A_ABORT};
        switch (phase) {
            case SELECT:
                if (bore != BORE_EMPTY) return new int[]{IDLE, A_ABORT};          // someone loaded by hand meanwhile
                return ticks + 1 >= selectTicks ? new int[]{TO_ANGLE, A_NONE} : new int[]{SELECT, A_NONE};
            case TO_ANGLE:
                if (atAngle) return bore == BORE_SHOT ? new int[]{RAM_CHARGE, A_RAM_CHARGE} : new int[]{LIFT, A_NONE};
                return ticks + 1 >= ANGLE_MAX ? new int[]{IDLE, A_ABORT} : new int[]{TO_ANGLE, A_NONE};
            case LIFT:
                if (bore != BORE_EMPTY) return new int[]{IDLE, A_ABORT};
                return ticks + 1 >= LIFT_TICKS ? new int[]{RAM_SHOT, A_RAM_SHOT} : new int[]{LIFT, A_NONE};
            case RAM_SHOT:
                if (ticks == 0 && !rammed) return new int[]{IDLE, A_ABORT};         // the breech refused the projectile
                return ticks + 1 >= RAM_TICKS ? new int[]{RAM_CHARGE, A_RAM_CHARGE} : new int[]{RAM_SHOT, A_NONE};
            case RAM_CHARGE:
                if (ticks == 0 && !rammed) return new int[]{IDLE, A_ABORT};         // projectile in, charge refused: next cycle charge-only
                return ticks + 1 >= RAM_TICKS ? new int[]{RETURN, A_NONE} : new int[]{RAM_CHARGE, A_NONE};
            case RETURN:
                return ticks + 1 >= RETURN_TICKS ? new int[]{IDLE, A_DONE} : new int[]{RETURN, A_NONE};
            default:
                return new int[]{IDLE, A_ABORT};
        }
    }

    /** Slow auto refill: one item every {@code REFILL_TICKS} while a cell of that ring is free. */
    public static final int REFILL_TICKS = 20;

    public static boolean refillNow(long gameTime, int freeCells) {
        return freeCells > 0 && gameTime % REFILL_TICKS == 0;
    }
}
