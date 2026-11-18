package com.yourname.radaraddon.crew.backend;

/**
 * CREW-L1 (PL-027, user 11-18 1–4): the T-72-style carousel autoloader's load cycle, pure (no Minecraft types; tested in
 * tools/ai/test_crew_rules.py on this class). User 11-18 "完全参考 t90 的自动装弹机": every carousel position is a two-tier
 * CASSETTE (projectile lying in the lower tier, its charge in the upper); the carousel turns cassettes; an elevator carriage
 * lifts the whole cassette to the breech line; a chain rammer rams the projectile, the carriage steps the cassette one tier
 * (down: the charge rides above the projectile) to bring the charge to the line, the chain rams the charge, the empty cassette
 * goes back down into the carousel. One cycle ≈ 7 s: SELECT → TO_ANGLE → LIFT_CASSETTE → RAM_PROJECTILE → STEP_TIER →
 * RAM_CHARGE → LOWER_CASSETTE → RETURN → IDLE. Nothing leaves a cassette before its ram is taken (the bore moved on), so an
 * abort loses or duplicates nothing; an abort with the cassette up lowers it first (rounds stay in it). A bore with only the
 * projectile in starts a charge-only cycle (its cassette: SELECT → TO_ANGLE → LIFT → STEP → RAM_CHARGE → LOWER → RETURN).
 * Top-level.
 */
public final class CrewAutoloaderRules {
    private CrewAutoloaderRules() {}

    public static final int IDLE = 0, SELECT = 1, TO_ANGLE = 2, LIFT_CASSETTE = 3, RAM_PROJECTILE = 4, STEP_TIER = 5, RAM_CHARGE = 6,
            LOWER_CASSETTE = 7, RETURN = 8;
    /** The names before the T-90 rework (same phases). */
    public static final int LIFT = LIFT_CASSETTE, RAM_SHOT = RAM_PROJECTILE;
    /** Slot UNITS (user 11-18: 16 units; a big round takes 2, a standard 1); a cassette per round. */
    public static final int SLOTS = 16;
    /**
     * Carousel turn per unit; the elevator lift (~1.5 s); each chain ram, out and back (~0.8 s); the one-tier step; the lowering
     * (~1 s); the hand-back (ticks). Waiting for the loading angle gives up after ANGLE_MAX.
     */
    public static final int TICKS_PER_CELL = 2, LIFT_TICKS = 30, RAM_TICKS = 16, STEP_TICKS = 8, LOWER_TICKS = 20, RETURN_TICKS = 10,
            ANGLE_MAX = 80;
    /**
     * Demo run 11-18: right after the projectile the QF breech refuses the cartridge for ~15 ticks (its cooldown) - a ram the
     * breech refuses is tried again every {@code RAM_RETRY} ticks in the same phase, and only after {@code RAM_WAIT} ticks
     * without success does the cycle give up (before: abort + restart every tick).
     */
    public static final int RAM_RETRY = 4, RAM_WAIT = 40;
    /** The loading angle (deg, the trunnion's own elevation), clamped into the gun's range; arrival tolerance (deg). */
    public static final double LOAD_ANGLE = 0.0, ANGLE_TOL = 0.5;

    /** Bore as the gun's port reads it (GroundTurretPort.BORE_*: empty / projectile only / ready / unknown breech). */
    public static final int BORE_EMPTY = 0, BORE_SHOT = 1, BORE_READY = 2, BORE_UNKNOWN = -1;

    /** What the block entity does this tick (besides moving the parts). */
    public static final int A_NONE = 0, A_RAM_SHOT = 1, A_RAM_CHARGE = 2, A_ABORT = 3, A_DONE = 4;

    /** The gun's elevation is the autoloader's (the gunner's pitch suppressed) from TO_ANGLE until the charge is in. */
    public static boolean holdsPitch(int phase) {
        return phase == TO_ANGLE || raised(phase);
    }

    /** The cassette is up on the elevator (an abort lowers it before the cycle ends). */
    public static boolean raised(int phase) {
        return phase == LIFT_CASSETTE || phase == RAM_PROJECTILE || phase == STEP_TIER || phase == RAM_CHARGE;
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

    /** Every cycle starts by turning the carousel to its cassette (a charge-only cycle too: the charge rides in its cassette). */
    public static int firstPhase(int bore) {
        return SELECT;
    }

    /**
     * Demo run 11-18 (a round both in the bore and still in its cell): did the breech take what was rammed? Decided by the bore
     * moving to the next state ({@link com.yourname.radaraddon.crew.CrewAmmoRules#accepted}, the crew loader's rule), never by
     * the stack handed back: CBC returns the very same stack when it refuses, but when it accepts it may hand back the spent
     * cartridge it pulled out to make room - a non-empty stack that still means "taken".
     */
    public static boolean taken(int boreBefore, int boreAfter, boolean charge) {
        return com.yourname.radaraddon.crew.CrewAmmoRules.accepted(boreBefore, boreAfter, charge);
    }

    /**
     * A stack the breech handed back that is not the one passed in (identity) and not empty: keep it aboard (a spent cartridge
     * is real), unless the round was refused and the stack is our own round returned (the cell still holds it).
     */
    public static boolean keepBack(boolean taken, boolean backIsOther, boolean backSameKind) {
        return backIsOther && (taken || !backSameKind);
    }

    /**
     * One tick of a running cycle: {next phase, action}. {@code ticks} = ticks already spent in {@code phase};
     * {@code selectTicks} = how long SELECT takes this cycle; {@code ok} = turret up, crew's lease, not stowing; {@code atAngle} =
     * the gun is at the loading angle; {@code bore} = the bore now; {@code ramAge} = in a ram phase, ticks since the breech
     * took the round ({@link #taken}), -1 while not yet (the ram is tried again every {@link #RAM_RETRY} ticks until
     * {@link #RAM_WAIT}). An abort leaves every round in its cassette; with the cassette up it goes to LOWER_CASSETTE first.
     */
    public static int[] step(int phase, int ticks, int selectTicks, boolean ok, boolean atAngle, int bore, int ramAge) {
        if (phase == IDLE) return new int[]{IDLE, A_NONE};
        if (!ok && phase != LOWER_CASSETTE && phase != RETURN) return abort(phase);
        switch (phase) {
            case SELECT:
                if (bore != BORE_EMPTY && bore != BORE_SHOT) return abort(phase);          // loaded meanwhile / unknown breech
                return ticks + 1 >= selectTicks ? new int[]{TO_ANGLE, A_NONE} : new int[]{SELECT, A_NONE};
            case TO_ANGLE:
                if (bore != BORE_EMPTY && bore != BORE_SHOT) return abort(phase);
                if (atAngle) return new int[]{LIFT_CASSETTE, A_NONE};
                return ticks + 1 >= ANGLE_MAX ? abort(phase) : new int[]{TO_ANGLE, A_NONE};
            case LIFT_CASSETTE:
                if (ticks + 1 < LIFT_TICKS) return new int[]{LIFT_CASSETTE, A_NONE};
                if (bore == BORE_EMPTY) return new int[]{RAM_PROJECTILE, A_RAM_SHOT};
                if (bore == BORE_SHOT) return new int[]{STEP_TIER, A_NONE};                 // charge-only (or a shell loaded by hand meanwhile)
                return abort(phase);
            case RAM_PROJECTILE:
            case RAM_CHARGE: {
                boolean shot = phase == RAM_PROJECTILE;
                int act = shot ? A_RAM_SHOT : A_RAM_CHARGE;
                if (ramAge < 0) {                                                   // not taken yet: wait out the breech
                    if (bore != (shot ? BORE_EMPTY : BORE_SHOT)) return abort(phase);   // loaded by someone else
                    if (ticks + 1 >= RAM_WAIT) return abort(phase);                 // refused too long: rounds stay in the cassette
                    return (ticks + 1) % RAM_RETRY == 0 ? new int[]{phase, act} : new int[]{phase, A_NONE};
                }
                if (ramAge + 1 < RAM_TICKS) return new int[]{phase, A_NONE};          // the chain goes out and back
                return shot ? new int[]{STEP_TIER, A_NONE} : new int[]{LOWER_CASSETTE, A_NONE};
            }
            case STEP_TIER:
                if (bore != BORE_SHOT) return abort(phase);
                return ticks + 1 >= STEP_TICKS ? new int[]{RAM_CHARGE, A_RAM_CHARGE} : new int[]{STEP_TIER, A_NONE};
            case LOWER_CASSETTE:
                return ticks + 1 >= LOWER_TICKS ? new int[]{RETURN, A_NONE} : new int[]{LOWER_CASSETTE, A_NONE};
            case RETURN:
                return ticks + 1 >= RETURN_TICKS ? new int[]{IDLE, A_DONE} : new int[]{RETURN, A_NONE};
            default:
                return new int[]{IDLE, A_ABORT};
        }
    }

    /** Abort from {@code phase}: the cassette up -> lower it first (the cycle then ends through RETURN), else straight to IDLE. */
    static int[] abort(int phase) {
        return new int[]{raised(phase) ? LOWER_CASSETTE : IDLE, A_ABORT};
    }

    /**
     * The carriage's height (blocks above its rest in the carousel) in {@code phase} at {@code t} ticks (partial ok), for the
     * renderer: {@code line} = the lift that puts the lower (projectile) tier on the breech line, {@code tier} = one tier's
     * height (STEP_TIER steps down by it so the upper tier - the charge - comes to the line). A charge-only cycle lifts straight
     * to the charge's height.
     */
    public static double carriage(int phase, double t, double line, double tier, boolean chargeOnly) {
        double top = chargeOnly ? line - tier : line;
        switch (phase) {
            case LIFT_CASSETTE: return top * Math.min(1, Math.max(0, t / LIFT_TICKS));
            case RAM_PROJECTILE: return line;
            case STEP_TIER: return chargeOnly ? line - tier : line - tier * Math.min(1, Math.max(0, t / STEP_TICKS));
            case RAM_CHARGE: return line - tier;
            case LOWER_CASSETTE: return (line - tier) * Math.max(0, 1 - t / LOWER_TICKS);
            default: return 0;
        }
    }

    /** The chain's reach (0..1 of its stroke) in a ram phase {@code age} ticks after the breech took the round: out, then back. */
    public static double chain(double age) {
        if (age < 0) return 0.35;                                                   // pressing a round the breech still refuses
        double f = Math.min(1, age / RAM_TICKS);
        return f < 0.5 ? f * 2 : (1 - f) * 2;
    }

    // ---- the footprint (user 11-18: "这种起码都有3x3x1那么大"; then "3.5x3.5 之类的 然后再做一个 4x4 的") ---------------

    /** The two sizes: 3 x 3 x 1 ({@code crew_autoloader}) and 4 x 4 x 1 ({@code crew_autoloader_large}). */
    public static final int SMALL = 3, LARGE = 4;
    /** Cells of the 3 x 3 footprint (one block, a part state each); the centre one is the controller (storage, cycle, drawing). */
    public static final int PARTS = 9, CENTER = 4;

    /** Cells of a {@code size} x {@code size} footprint. */
    public static int parts(int size) {
        return size * size;
    }

    /** Cells before the controller on each axis: 1 for both sizes (3: -1..1; 4: -1..2, the controller one of the 4 inner cells). */
    static int lo(int size) {
        return (size - 1) / 2;
    }

    /** The controller's part index (offset 0, 0): 4 in the 3 x 3, 5 in the 4 x 4. */
    public static int center(int size) {
        return lo(size) * size + lo(size);
    }

    /** {dx, dz} of {@code part} from the controller, world axes (a square, so the gun's facing does not move it). */
    public static int[] partOffset(int size, int part) {
        return new int[]{part % size - lo(size), part / size - lo(size)};
    }

    /** The part at {dx, dz} from the controller; -1 outside the footprint. */
    public static int partAt(int size, int dx, int dz) {
        int x = dx + lo(size), z = dz + lo(size);
        return x < 0 || x >= size || z < 0 || z >= size ? -1 : z * size + x;
    }

    /**
     * The ring's centre in the controller block's own coordinates (x = z): its centre (0.5) in the 3 x 3; in the 4 x 4 the corner
     * the four inner cells share (1.0: the controller is the inner cell on the -x / -z side).
     */
    public static double ringCentre(int size) {
        return size / 2.0 - lo(size);
    }

    /**
     * The ring's drawn outer edge (blocks from its centre; user 11-18 "模型可以稍微做大一点 3.5x3.5 之类的"): 1.75 for the 3 x 3
     * (0.25 past the footprint on each side), 2.25 for the 4 x 4 (drawn to 4.5).
     */
    public static double ringEdge(int size) {
        return size / 2.0 + 0.25;
    }

    /** Placing it needs every cell free / replaceable ({@code free} by part index); else refused with a hint. */
    public static boolean footprintFree(int size, boolean[] free) {
        if (free == null || free.length != parts(size)) return false;
        for (boolean f : free) if (!f) return false;
        return true;
    }

    /** The 3 x 3 forms (kept for the callers / tests written before the 4 x 4). */
    public static int[] partOffset(int part) {
        return partOffset(SMALL, part);
    }

    public static int partAt(int dx, int dz) {
        return partAt(SMALL, dx, dz);
    }

    public static boolean footprintFree(boolean[] free) {
        return footprintFree(SMALL, free);
    }

    /** Slow auto refill: one item every {@code REFILL_TICKS} while a cell of that ring is free. */
    public static final int REFILL_TICKS = 20;

    public static boolean refillNow(long gameTime, int freeCells) {
        return freeCells > 0 && gameTime % REFILL_TICKS == 0;
    }

    // ------------------------------------------------------------ slot units (user 11-18, overrides PL-027's "22")

    /**
     * User 11-18: rounds are drawn at their REAL model size, so the ring holds 16 slot units; a big round (cross-section at
     * least {@link #BIG_MIN_PX} px, e.g. every CBC big-cannon projectile: ProjectileBlock's shape is 10 x 16 x 10 px) takes 2
     * units, a standard one (smaller add-on shells, non-block items) 1 -> 8 big or 16 standard, mixed while the units last.
     * Each slot is a projectile + its charge (T-72): projectile cell u over charge cell u.
     */
    public static final int BIG_UNITS = 2, STD_UNITS = 1;
    /** Cross-section (px of 16) from which a round is big. CBC's own shells are exactly 10 px (not 12), so the bound is >= 10. */
    public static final double BIG_MIN_PX = 10.0;

    public static boolean big(double crossPx) {
        return crossPx >= BIG_MIN_PX - 1e-6;
    }

    /** A projectile block's cross-section in px: the middle of its shape's three sizes (the longest is its length). */
    public static double crossPx(double dx, double dy, double dz) {
        double[] d = {dx * 16, dy * 16, dz * 16};
        java.util.Arrays.sort(d);
        return d[1];
    }

    public static int units(boolean big) {
        return big ? BIG_UNITS : STD_UNITS;
    }

    /**
     * Units taken: {@code sizes[u]} = the projectile starting at unit u (0 none, 1 standard, 2 big - a big one also takes u + 1),
     * {@code charge[u]} = charge cell u filled (a charge alone keeps its unit for the projectile that pairs with it).
     */
    public static boolean[] occupied(int[] sizes, boolean[] charge) {
        boolean[] o = new boolean[SLOTS];
        for (int u = 0; u < SLOTS; u++) {
            if (sizes[u] > 0 || charge[u]) o[u] = true;
            if (sizes[u] >= BIG_UNITS && u + 1 < SLOTS) o[u + 1] = true;
        }
        return o;
    }

    public static int usedUnits(int[] sizes, boolean[] charge) {
        int n = 0;
        for (boolean b : occupied(sizes, charge)) if (b) n++;
        return n;
    }

    /**
     * Where a projectile goes: first a unit whose charge waits alone, then a free unit; a big round only on an even unit with the
     * next unit free too (8 big fill the ring exactly). -1 = no room (refused, with a hint).
     */
    public static int placeShot(int[] sizes, boolean[] charge, boolean big) {
        boolean[] o = occupied(sizes, charge);
        for (int pass = 0; pass < 2; pass++) {
            for (int u = 0; u < SLOTS; u++) {
                if (big && (u % 2 != 0 || u + 1 >= SLOTS || o[u + 1])) continue;
                boolean lone = sizes[u] == 0 && charge[u];
                if (pass == 0 ? lone : !o[u]) return u;
            }
        }
        return -1;
    }

    /** Where a charge goes: the first projectile without its charge, else a free unit (kept for its projectile); -1 none. */
    public static int placeCharge(int[] sizes, boolean[] charge) {
        for (int u = 0; u < SLOTS; u++) if (sizes[u] > 0 && !charge[u]) return u;
        boolean[] o = occupied(sizes, charge);
        for (int u = 0; u < SLOTS; u++) if (!o[u]) return u;
        return -1;
    }

    // ------------------------------------------------------------ the ring at real size

    /** The 3 x 3 ring's drawn outer edge ({@link #ringEdge}). */
    public static final double RING_EDGE = 1.75;

    /** A round's angle (deg, about +Y as the renderer turns it): the middle of its units, after the carousel turned. */
    public static double unitDeg(int start, int units, double carouselDeg) {
        return (start + (units - 1) / 2.0) * 360.0 / SLOTS - carouselDeg;
    }

    /**
     * T-90 (user 11-18): a round lies radially with its NOSE INWARD (toward the carousel's centre), so at the loading position
     * (behind the breech) it points at the gun. Its outward direction {x, z} = (0, 0, +1) turned by {@link #unitDeg} (the
     * renderer's frame, +z = behind the gun at 0 deg); the nose is the opposite.
     */
    public static double[] outDir(int start, int units, double carouselDeg) {
        double t = Math.toRadians(unitDeg(start, units, carouselDeg));
        return new double[]{Math.sin(t), Math.cos(t)};
    }

    public static double[] noseDir(int start, int units, double carouselDeg) {
        double[] o = outDir(start, units, carouselDeg);
        return new double[]{-o[0], -o[1]};
    }

    /** A round of {@code length} at real size: its centre's radius, its outer end on the ring's edge (3 x 3). */
    public static double centreRadius(double length) {
        return centreRadius(SMALL, length);
    }

    public static double centreRadius(int size, double length) {
        return ringEdge(size) - length / 2;
    }

    /**
     * How far (blocks, along the radius) the inner ends of real-size rounds {@code length} long and {@code width} wide still
     * overlap their neighbours ({@code units} units each) on the ring of {@code size}: 0 = none. 3 x 3 drawn to 3.5, CBC big
     * (1 x 0.625): inner ends at 0.75, clear from 0.82 -> 0.07; 4 x 4 drawn to 4.5: inner ends at 1.25 -> 0.
     */
    public static double innerOverlap(int size, double length, double width, int units) {
        return Math.max(0, clearRadius(width, units) - (ringEdge(size) - length));
    }

    /**
     * The radius from which {@code units} units' arc is wide enough for a round {@code width} wide: inside it neighbours at real
     * size would touch (the renderer covers that part with the centre drum). CBC big: 0.625 / (2 sin 22.5 deg) = 0.82.
     */
    public static double clearRadius(double width, int units) {
        return width / (2 * Math.sin(units * Math.PI / SLOTS));
    }
}
