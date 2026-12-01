package com.yourname.radaraddon.crew.backend;

/**
 * CREW-L1 (PL-027, user 11-18 1–4): the T-72-style carousel autoloader's load cycle, pure (no Minecraft types; tested in
 * tools/ai/test_crew_rules.py on this class). User 11-18 "完全参考 t90 的自动装弹机": every carousel position is a two-tier
 * CASSETTE (projectile lying in the lower tier, its charge in the upper); the carousel turns cassettes; an elevator carriage
 * lifts the whole cassette to the breech line; a chain rammer rams the projectile, the carriage steps the cassette one tier
 * (down: the charge rides above the projectile) to bring the charge to the line, the chain rams the charge, the empty cassette
 * goes back down into the carousel. v3: the carousel sits in the hull under the ring; a load takes ~6.5 s next door, longer
 * the farther the carousel turns (up to ~15 s): SELECT → TO_ANGLE → LIFT_CASSETTE → RAM_PROJECTILE → STEP_TIER →
 * RAM_CHARGE → LOWER_CASSETTE → RETURN → IDLE. Nothing leaves a cassette before its ram is taken (the bore moved on), so an
 * abort loses or duplicates nothing; an abort with the cassette up lowers it first (rounds stay in it). A bore with only the
 * projectile in starts a charge-only cycle (its cassette: SELECT → TO_ANGLE → LIFT → STEP → RAM_CHARGE → LOWER → RETURN).
 * Top-level.
 */
public final class CrewAutoloaderRules {
    private CrewAutoloaderRules() {}

    public static final int IDLE = 0, SELECT = 1, TO_ANGLE = 2, LIFT_CASSETTE = 3, RAM_PROJECTILE = 4, STEP_TIER = 5, RAM_CHARGE = 6,
            LOWER_CASSETTE = 7, RETURN = 8;
    /** LOADER-OPEN-1 (appended, old values unchanged): the hoist / rammer / catcher group turns to the gun's breech (open mode only). */
    public static final int ALIGN = 9;
    /** The names before the T-90 rework (same phases). */
    public static final int LIFT = LIFT_CASSETTE, RAM_SHOT = RAM_PROJECTILE;
    /** Slot UNITS (user 11-18: 16 units; a big round takes 2, a standard 1); a cassette per round. */
    public static final int SLOTS = 16;
    /**
     * v3 (reference: a T-72 loads in ~6 s, up to ~15 s when the carousel must turn far): the carousel turns the shortest way,
     * {@code SELECT_BASE} + {@code TICKS_PER_DEG} per degree (a cassette next door ~1.4 s, half a turn ~9 s); the hoist's
     * lift (~1.3 s); each chain ram out and back (0.8 s); the one-tray step; the lowering (~1.1 s); the hand-back (ticks).
     * Waiting for the loading angle gives up after ANGLE_MAX.
     */
    public static final int SELECT_BASE = 6, LIFT_TICKS = 26, RAM_TICKS = 16, STEP_TICKS = 8, LOWER_TICKS = 22, RETURN_TICKS = 6,
            ANGLE_MAX = 80;
    public static final double TICKS_PER_DEG = 1.0;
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

    /** What the block entity does this tick (besides moving the parts). User 11-19: + close the QF breech. */
    public static final int A_NONE = 0, A_RAM_SHOT = 1, A_RAM_CHARGE = 2, A_ABORT = 3, A_DONE = 4, A_CLOSE_BREECH = 5;

    /**
     * User 11-19 ("送药包的时候就没有播放动画 ... 第二波的时候才送的药包"; "没有和 CBC 的这个炮闩联动，一直都是关着炮闩装填，抛壳也是"):
     * the CBC quick-firing breech is driven, not rammed through. Its state for the cycle: {@link #BREECH_NONE} = not a QF
     * breech (or unreadable: the closed-breech insert, retried, as before), else closed / moving (CBC's own open-close
     * animation) / open (fully, past its interaction cooldown: CBC hand-loads only then). Root cause of the user's report,
     * read from CBC 5.8.2: the closed-breech insert (CannonMountPoint.bigCannonInsert) accepts a round only with the breech
     * closed and its loading cooldown run out, and sets that cooldown (config quickfiringBreechLoadingCooldown, default 40
     * ticks) after the projectile - longer than {@link #RAM_WAIT}: the charge was always refused, the cycle aborted, and the
     * next one loaded "charge only". With the breech open the hand-loading path has no loading cooldown: the charge goes in
     * right after the projectile, in the same cycle.
     */
    public static final int BREECH_NONE = -1, BREECH_CLOSED = 0, BREECH_MOVING = 1, BREECH_OPEN = 2;
    /** A ram waits for the breech to open at most this long (ticks), then the cycle aborts (truly stuck). */
    public static final int BREECH_WAIT = 200;
    /** The breech's open / close is driven to take about this long (ticks): CBC's own opening time, run faster when the server's config is slower. */
    public static final int BREECH_TICKS = 5;

    /** CBC animation ticks per game tick so a breech whose opening takes {@code openingTime} ticks opens in about {@link #BREECH_TICKS}. */
    public static int breechSpeed(int openingTime) {
        return openingTime <= BREECH_TICKS ? 1 : (openingTime + BREECH_TICKS - 1) / BREECH_TICKS;
    }

    /** CBC's QF breech as read: open (and past its interaction cooldown), moving, or closed. */
    public static int breechState(int openProgress, int openingTime, int openDirection) {
        if (openDirection < 0) return openProgress <= 0 ? BREECH_CLOSED : BREECH_MOVING;   // closing (the chain must be out)
        if (openProgress >= Math.max(1, openingTime)) return BREECH_OPEN;                  // CBC's isOpen, past its cooldown
        return openProgress <= 0 && openDirection == 0 ? BREECH_CLOSED : BREECH_MOVING;
    }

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

    /** Ticks SELECT takes to turn the carousel from {@code fromDeg} to {@code toDeg} the shortest way (v3). */
    public static int selectTicks(double fromDeg, double toDeg) {
        return SELECT_BASE + (int) Math.round(Math.abs(CrewAutoloaderGeom.shortest(fromDeg, toDeg)) * TICKS_PER_DEG);
    }

    /**
     * The carousel's angle (deg) {@code t} ticks into SELECT, turning from {@code from} by {@code delta} (signed, the shortest
     * way): accelerates and brakes ({@link CrewAutoloaderGeom#ease}).
     */
    public static double carouselAt(double from, double delta, double t, int selectTicks) {
        return from + delta * CrewAutoloaderGeom.ease(t / Math.max(1, selectTicks));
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
        return step(phase, ticks, selectTicks, ok, atAngle, bore, ramAge, BREECH_NONE);
    }

    /**
     * {@link #step} with the gun's QF breech ({@code breech}: {@link #BREECH_NONE} = the closed-breech insert as before). A QF
     * breech: each ram waits for the breech to be fully open (the chain never strokes into a closed breech; given up after
     * {@link #BREECH_WAIT}), then rams at once (hand-loading has no cooldown: projectile and charge in the same cycle); the
     * breech is closed once the chain is back from the charge ({@link #A_CLOSE_BREECH} on the way to LOWER_CASSETTE).
     */
    public static int[] step(int phase, int ticks, int selectTicks, boolean ok, boolean atAngle, int bore, int ramAge, int breech) {
        return step(phase, ticks, selectTicks, ok, atAngle, bore, ramAge, breech, -1, false);
    }

    /**
     * LOADER-OPEN-1: {@link #step} with {@code alignTicks} (&ge; 0: the open mode - SELECT goes on to {@link #ALIGN}, which
     * takes that long, then TO_ANGLE; &lt; 0: no ALIGN, as before) and {@code big} (the 4 x 4 big-round carousel: lift and ram
     * {@link #SLOW_BIG} slower, {@link #liftTicks} / {@link #ramTicks}).
     */
    public static int[] step(int phase, int ticks, int selectTicks, boolean ok, boolean atAngle, int bore, int ramAge, int breech,
                             int alignTicks, boolean big) {
        if (phase == IDLE) return new int[]{IDLE, A_NONE};
        boolean qf = breech != BREECH_NONE;
        if (!ok && phase != LOWER_CASSETTE && phase != RETURN) return abort(phase);
        switch (phase) {
            case SELECT:
                if (bore != BORE_EMPTY && bore != BORE_SHOT) return abort(phase);          // loaded meanwhile / unknown breech
                return ticks + 1 >= selectTicks ? new int[]{alignTicks >= 0 ? ALIGN : TO_ANGLE, A_NONE} : new int[]{SELECT, A_NONE};
            case ALIGN:
                if (bore != BORE_EMPTY && bore != BORE_SHOT) return abort(phase);
                return ticks + 1 >= Math.max(1, alignTicks) ? new int[]{TO_ANGLE, A_NONE} : new int[]{ALIGN, A_NONE};
            case TO_ANGLE:
                if (bore != BORE_EMPTY && bore != BORE_SHOT) return abort(phase);
                if (atAngle) return new int[]{LIFT_CASSETTE, A_NONE};
                return ticks + 1 >= ANGLE_MAX ? abort(phase) : new int[]{TO_ANGLE, A_NONE};
            case LIFT_CASSETTE:
                if (ticks + 1 < liftTicks(big)) return new int[]{LIFT_CASSETTE, A_NONE};
                if (bore == BORE_EMPTY) return new int[]{RAM_PROJECTILE, !qf || breech == BREECH_OPEN ? A_RAM_SHOT : A_NONE};
                if (bore == BORE_SHOT) return new int[]{STEP_TIER, A_NONE};                 // charge-only (or a shell loaded by hand meanwhile)
                return abort(phase);
            case RAM_PROJECTILE:
            case RAM_CHARGE: {
                boolean shot = phase == RAM_PROJECTILE;
                int act = shot ? A_RAM_SHOT : A_RAM_CHARGE;
                if (ramAge < 0) {                                                   // not taken yet: wait out the breech
                    if (bore != (shot ? BORE_EMPTY : BORE_SHOT)) return abort(phase);   // loaded by someone else
                    if (qf) {                                                       // user 11-19: the QF breech open, then at once
                        if (ticks + 1 >= BREECH_WAIT) return abort(phase);
                        return new int[]{phase, breech == BREECH_OPEN ? act : A_NONE};
                    }
                    if (ticks + 1 >= RAM_WAIT) return abort(phase);                 // refused too long: rounds stay in the cassette
                    return (ticks + 1) % RAM_RETRY == 0 ? new int[]{phase, act} : new int[]{phase, A_NONE};
                }
                if (ramAge + 1 < ramTicks(big)) return new int[]{phase, A_NONE};          // the chain goes out and back
                return shot ? new int[]{STEP_TIER, A_NONE} : new int[]{LOWER_CASSETTE, qf ? A_CLOSE_BREECH : A_NONE};
            }
            case STEP_TIER:
                if (bore != BORE_SHOT) return abort(phase);
                return ticks + 1 >= STEP_TICKS ? new int[]{RAM_CHARGE, !qf || breech == BREECH_OPEN ? A_RAM_CHARGE : A_NONE} : new int[]{STEP_TIER, A_NONE};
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

    // ---- the footprint (user 11-18: "这种起码都有3x3x1那么大"; then "3.5x3.5 之类的 然后再做一个 4x4 的"; v4: "车体层不行 因为炮塔结构的问题
    // 必须加在上面 … 得加到组成炮塔结构的方块的上面一层")

    /** The two sizes: 3 x 3 x 1 ({@code crew_autoloader}) and 4 x 4 x 1 ({@code crew_autoloader_large}). */
    public static final int SMALL = 3, LARGE = 4;
    /** Part indices of the 3 x 3 (one block, a part state each; the hollow centre's index is never placed). */
    public static final int PARTS = 9;
    /** v4: the controller (storage, cycle, drawing) is the ring cell at (0, -1) from the hollow's first cell, both sizes. */
    public static final int CTRL_DX = 0, CTRL_DZ = -1;

    /** Part indices of a {@code size} x {@code size} footprint (hollow ones included: index space of the part state). */
    public static int parts(int size) {
        return size * size;
    }

    /** Cells before the hollow's first cell C on each axis: 1 for both sizes (3: -1..1; 4: -1..2). */
    static int lo(int size) {
        return (size - 1) / 2;
    }

    /** {dx, dz} of {@code part} from the hollow's first cell C (world axes; a square, the gun's facing does not move it). */
    public static int[] partOffset(int size, int part) {
        return new int[]{part % size - lo(size), part / size - lo(size)};
    }

    /** The part at {dx, dz} from C; -1 outside the footprint. */
    public static int partAt(int size, int dx, int dz) {
        int x = dx + lo(size), z = dz + lo(size);
        return x < 0 || x >= size || z < 0 || z >= size ? -1 : z * size + x;
    }

    /**
     * v4: the footprint is a RING round a hollow centre the turret's central column passes through (the trunnion's stand /
     * pillar, as on the user's turret): the 3 x 3's centre cell, the 4 x 4's inner 2 x 2. A hollow cell is never placed and
     * may hold any block.
     */
    public static boolean hollow(int size, int dx, int dz) {
        if (size == LARGE) return dx >= 0 && dx <= 1 && dz >= 0 && dz <= 1;
        return dx == 0 && dz == 0;
    }

    public static boolean hollowPart(int size, int part) {
        int[] o = partOffset(size, part);
        return hollow(size, o[0], o[1]);
    }

    /** The cells actually placed: 8 for the 3 x 3, 12 for the 4 x 4. */
    public static int ringCells(int size) {
        int n = 0;
        for (int p = 0; p < parts(size); p++) if (!hollowPart(size, p)) n++;
        return n;
    }

    /** The controller's part index (a ring cell, (0, -1) from C): 1 in the 3 x 3, 1 in the 4 x 4. */
    public static int controller(int size) {
        return partAt(size, CTRL_DX, CTRL_DZ);
    }

    /**
     * The carousel's axis (x, z) from the controller cell's corner, when the turret's column is not known: the hollow's middle
     * - the 3 x 3's centre cell's centre (0.5, 1.5), the 4 x 4's inner corner (1.0, 2.0). With the column known it is that
     * column's centre ({@link #axisOn}).
     */
    public static double[] axisFromController(int size) {
        double h = size == LARGE ? 1.0 : 0.5;
        return new double[]{h - CTRL_DX, h - CTRL_DZ};
    }

    /**
     * v4: the carousel turns round the turret's column when that column (the trunnion's) stands in the hollow: {dx, dz} of the
     * column from C; else the hollow's middle. From the controller cell's corner.
     */
    public static double[] axisOn(int size, int colDx, int colDz, boolean colKnown) {
        if (colKnown && hollow(size, colDx, colDz)) return new double[]{colDx + 0.5 - CTRL_DX, colDz + 0.5 - CTRL_DZ};
        return axisFromController(size);
    }

    /**
     * Placing it: C from the spot the player points at ({@code px, pz}) and the turret column found near it ({@code cx, cz},
     * {@code found}): the column goes into the hollow - the 3 x 3's centre is the column; the 4 x 4 takes the column into the
     * inner 2 x 2 on the side the player stands (so the spot stays inside the footprint). No column: C is the spot. {C.x, C.z}.
     */
    public static int[] centreFor(int size, int px, int pz, int cx, int cz, boolean found) {
        if (!found) return new int[]{px, pz};
        if (size != LARGE) return new int[]{cx, cz};
        return new int[]{cx - (px < cx ? 1 : 0), cz - (pz < cz ? 1 : 0)};
    }

    /**
     * Height a two-tier cassette reaches above the carousel's layer (its floor 2.5 px up + the cassette); the layer above must
     * leave that free inside the ring and the gun must sit at least two layers up ({@link #gunClear}).
     */
    public static final double TOP = 2.5 / 16.0 + 23 / 16.0;

    /** The gun's lowest cell {@code gunY} clears the cassettes on a carousel in layer {@code y}. */
    public static boolean gunClear(int y, int gunY) {
        return gunY >= y + (int) Math.ceil(TOP);
    }

    /** Placing needs every RING cell free / replaceable ({@code free} by part index; hollow ones are not looked at). */
    public static boolean footprintFree(int size, boolean[] free) {
        if (free == null || free.length != parts(size)) return false;
        for (int p = 0; p < free.length; p++) if (!hollowPart(size, p) && !free[p]) return false;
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

    /**
     * The ring's drawn outer edge (blocks from its axis; user 11-18 "3.5x3.5 之类的"): 1.78 for the 3 x 3 (its cassettes' inner
     * ends then clear the hollow centre's block, corners 0.707 out), 2.25 for the 4 x 4 (drawn to 4.5).
     */
    public static double ringEdge(int size) {
        return size == LARGE ? 2.25 : 1.78;
    }

    /** Slow auto refill: one item every {@code REFILL_TICKS} while a cell of that ring is free. */
    public static final int REFILL_TICKS = 20;

    public static boolean refillNow(long gameTime, int freeCells) {
        return freeCells > 0 && gameTime % REFILL_TICKS == 0;
    }

    /**
     * User 11-18 ("把炮弹推入炮后炮弹怎么还在弹药架上"; v4 log: {@code rammed ap_shot from cell 0} then {@code refilled he_shell
     * into cell 0} while that cassette was still on the hoist): the turret stores refill the carousel only while it is IDLE and
     * not starting a cycle this tick ({@code starting}); never during a cycle.
     */
    public static boolean mayRefill(int phase, boolean starting, long gameTime, int freeCells) {
        return phase == IDLE && !starting && refillNow(gameTime, freeCells);
    }

    /**
     * The units of the cassette that is away from the ring (on the hoist, from LIFT_CASSETTE until it is back down): {@code tray}
     * its start unit ({@code -1} none), {@code trayUnits} the units it took when the cycle picked it (a big round's cassette keeps
     * both units after its projectile left). Nothing may be put into these units until the cassette is back.
     */
    public static boolean[] away(int tray, int trayUnits) {
        boolean[] a = new boolean[SLOTS];
        if (tray < 0 || tray >= SLOTS) return a;
        for (int k = 0; k < Math.max(1, trayUnits) && tray + k < SLOTS; k++) a[tray + k] = true;
        return a;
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
        return placeShot(sizes, charge, big, null);
    }

    /** {@link #placeShot(int[], boolean[], boolean)} with the units of a cassette away on the hoist ({@link #away}) skipped. */
    public static int placeShot(int[] sizes, boolean[] charge, boolean big, boolean[] blocked) {
        boolean[] o = occupied(sizes, charge);
        for (int pass = 0; pass < 2; pass++) {
            for (int u = 0; u < SLOTS; u++) {
                if (blocked != null && (blocked[u] || big && u + 1 < SLOTS && blocked[u + 1])) continue;
                // The second unit only needs no projectile: a lone charge there stays (user 12-02: 16 charges in first
                // and no CBC shell would go in at all - "转盘放不下" on an empty projectile ring).
                if (big && (u % 2 != 0 || u + 1 >= SLOTS || sizes[u + 1] != 0)) continue;
                // A lone charge under the second unit of a big round is not free for another projectile.
                boolean lone = sizes[u] == 0 && charge[u] && !(u > 0 && sizes[u - 1] >= BIG_UNITS);
                if (pass == 0 ? lone : !o[u]) return u;
            }
        }
        return -1;
    }

    /** Where a charge goes: the first projectile without its charge, else a free unit (kept for its projectile); -1 none. */
    public static int placeCharge(int[] sizes, boolean[] charge) {
        return placeCharge(sizes, charge, null);
    }

    /** {@link #placeCharge(int[], boolean[])} with the units of a cassette away on the hoist ({@link #away}) skipped. */
    public static int placeCharge(int[] sizes, boolean[] charge, boolean[] blocked) {
        for (int u = 0; u < SLOTS; u++) if (sizes[u] > 0 && !charge[u] && (blocked == null || !blocked[u])) return u;
        boolean[] o = occupied(sizes, charge);
        for (int u = 0; u < SLOTS; u++) if (!o[u] && (blocked == null || !blocked[u])) return u;
        return -1;
    }

    // ---- LOADER-OPEN-1 (PL-029, user 11-23): the open, fixed-angle autoloader under a CBC mount ----------------------

    /** How the carousel serves a gun (saved): its turret's trunnion (as before) / the gun standing over it (open mode). */
    public static final int MODE_RING = 0, MODE_OPEN = 1;
    /** Who has the gun's elevation now, lowest to highest (card 3.3 r2: every one is taken over in the window; hints / hand-back). */
    public static final int OWNER_NONE = 0, OWNER_CREW = 1, OWNER_AI = 2, OWNER_TAOV = 3, OWNER_PLAYER = 4;
    /** The column over the carousel's control cell searched for the gun's mount / trunnion (blocks above it, both ends in). */
    public static final int COLUMN_MIN = 1, COLUMN_MAX = 4;
    /** Unbound: look for a gun every BIND_EVERY ticks; bound: read the owner every OWNER_EVERY ticks. */
    public static final int BIND_EVERY = 20, OWNER_EVERY = 2;
    /** Not taking the elevation: start only with the gun within ANGLE_TOL of the loading angle and still this many ticks. */
    public static final int STILL_TICKS = 10;
    /** A gun "still": its elevation moved less than this (deg) since the last tick. */
    public static final double STILL_EPS = 1.0e-3;
    /** The gun turned more than this (deg) since the head was aligned: align again (cassette up: lower it first). */
    public static final double REALIGN_DEG = 2.0;
    /** The breech in reach: at most REACH_H blocks from the carousel's axis horizontally, REACH_UP above its top. */
    public static final double REACH_H = 3.0, REACH_UP = 5.0;
    /** Our own laying toward the loading angle: at most this many deg per tick (r2 hand-back is one write). */
    public static final double LAY_STEP = 1.5;
    /** The 4 x 4 (big rounds): lift and ram this much slower than the 3 x 3. */
    public static final double SLOW_BIG = 1.25;
    /** realign(): nothing / align again / lower the cassette first. */
    public static final int R_NONE = 0, R_ALIGN = 1, R_LOWER = 2;

    public static int liftTicks(boolean big) {
        return big ? (int) Math.round(LIFT_TICKS * SLOW_BIG) : LIFT_TICKS;
    }

    public static int ramTicks(boolean big) {
        return big ? (int) Math.round(RAM_TICKS * SLOW_BIG) : RAM_TICKS;
    }

    /**
     * Which rounds a carousel takes. LOADER-OPEN-1 3.5 split them by cross-section, but every CBC big-cannon shell is
     * exactly 10 px and so "big": the 3 x 3 took no CBC shell at all (user 12-02: "crew_autoloader 以前是可以装大炮炮弹的").
     * Now the 3 x 3 takes every round as before the split (a big one 2 of its 16 units); the 4 x 4 stays big rounds only.
     */
    public static boolean accepts(int size, boolean big) {
        return size >= LARGE ? big : true;
    }

    /** Card 3.3: the owner of the gun's elevation from what is read (one level, the highest). */
    public static int loadOwner(boolean playerLaying, boolean taovRunning, boolean campaign, boolean ourAi, boolean crew) {
        if (playerLaying) return OWNER_PLAYER;
        if (taovRunning || campaign) return OWNER_TAOV;                  // a campaign unit's gun is never taken over either
        if (ourAi) return OWNER_AI;
        if (crew) return OWNER_CREW;
        return OWNER_NONE;
    }

    /** The trunnion's lease holder (TurretLease FREE 0 / AI 1 / CREW 2 / HAND 3) as an owner. */
    public static int leaseOwner(int holder) {
        return switch (holder) {
            case 3 -> OWNER_PLAYER;
            case 1 -> OWNER_AI;
            case 2 -> OWNER_CREW;
            default -> OWNER_NONE;
        };
    }

    /**
     * r2 (user 11-23: "装弹机本来就是辅助火炮装弹的 你不去抢俯仰装弹 你装填什么"): the loading window - from TO_ANGLE until the
     * charge is in and the breech closes (an abort: until the cassette is back down). The autoloader writes the elevation only
     * inside it, for every owner; outside it, never.
     */
    public static boolean inWindow(int phase, boolean aborted) {
        return phase == TO_ANGLE || raised(phase) || aborted && phase == LOWER_CASSETTE;
    }

    /** The window opened (+1: pause TAOV / take the elevation), closed (-1: resume / hand back) or neither (0). */
    public static int windowEdge(boolean was, boolean now) {
        return was == now ? 0 : now ? 1 : -1;
    }

    /** Ladder level 3: in the window, once at the loading angle, ticks off it by more than ANGLE_TOL beyond this = a fight. */
    public static final int FIGHT_TICKS = 5;

    /** The fight counter after this tick (counted only once the gun had arrived at the loading angle this window). */
    public static int fight(int count, boolean arrived, double pitch, double angle) {
        return arrived && !(Double.isFinite(pitch) && Math.abs(pitch - angle) <= ANGLE_TOL) ? count + 1 : count;
    }

    public static boolean fightLost(int count) {
        return count > FIGHT_TICKS;
    }

    /**
     * May an open-mode cycle start, as for the elevation: taken over (the default); only for a gun that lost a fight (ladder
     * level 3) the gun must already be within ANGLE_TOL of the loading angle and still {@link #STILL_TICKS}.
     */
    public static boolean mayBegin(boolean waitOnly, double pitch, double angle, int still) {
        if (!waitOnly) return true;
        return Double.isFinite(pitch) && Math.abs(pitch - angle) <= ANGLE_TOL && still >= STILL_TICKS;
    }

    /** r2 hand-back: write the old elevation back once only when nobody controls the gun (else they lay it themselves). */
    public static boolean handBack(int owner) {
        return owner == OWNER_NONE;
    }

    /**
     * The window's write this tick: TAOV held (level 1) or nobody on the gun - a small step toward the loading angle (nobody
     * else drives it); level 2 with someone driving - the loading angle itself, written last (then read back: {@link #fight}).
     */
    public static double windowWrite(int ladder, int owner, double pitch, double angle) {
        return ladder == 1 || owner == OWNER_NONE ? layStep(pitch, angle) : angle;
    }

    /** r2 review 2 #1: a TAOV hold is a lease - renewed every window tick, void once not renewed for this many ticks. */
    public static final int HOLD_LEASE = 5;

    public static boolean holdLive(long now, long renewedAt) {
        return now - renewedAt <= HOLD_LEASE;
    }

    /** Review #3: ram a projectile only into an empty bore, a charge only onto a projectile (else nothing is pushed this tick). */
    public static boolean mayRam(int bore, boolean charge) {
        return charge ? bore == BORE_SHOT : bore == BORE_EMPTY;
    }

    /** Review #2 (invariant 6): an open carousel gives the gun up to a turret's own carousel; a turret's carousel never starts while an open one serves it. */
    public static boolean openYields(boolean ringCarousel) {
        return ringCarousel;
    }

    public static boolean ringMayStart(boolean openServes) {
        return !openServes;
    }

    /** Ladder level actually used: 1 = TAOV paused (controllers held), 2 = written last each tick (no pause entry / nothing to pause). */
    public static int ladder(int paused) {
        return paused > 0 ? 1 : 2;
    }

    /** The gun's elevation still-counter after this tick. */
    public static int still(int before, double pitchNow, double pitchLast) {
        return Double.isFinite(pitchNow) && Double.isFinite(pitchLast) && Math.abs(pitchNow - pitchLast) < STILL_EPS ? before + 1 : 0;
    }

    /** One step of our own laying toward {@code want} (at most {@link #LAY_STEP}). */
    public static double layStep(double pitch, double want) {
        double d = want - pitch;
        return Math.abs(d) <= LAY_STEP ? want : pitch + Math.signum(d) * LAY_STEP;
    }

    /** -180..180. */
    public static double wrap180(double deg) {
        double d = ((deg % 360) + 540) % 360 - 180;
        return d == -180 ? 180 : d;
    }

    /** Card 3.4: the head's target - straight behind the gun (the gun's yaw + 180). */
    public static double headTarget(double gunYaw) {
        return wrap180(gunYaw + 180);
    }

    /** The head's turn from {@code from} to {@code to}: signed, the shortest way. */
    public static double headDelta(double from, double to) {
        return wrap180(to - from);
    }

    /** ALIGN's ticks: {@link #TICKS_PER_DEG} per degree turned (at least 1). */
    public static int alignTicks(double from, double to) {
        return Math.max(1, (int) Math.round(Math.abs(headDelta(from, to)) * TICKS_PER_DEG));
    }

    /** The gun's yaw moved from where the head was aligned to: nothing (&le; REALIGN_DEG), align again, or lower first (cassette up). */
    public static int realign(double alignedYaw, double gunYaw, boolean raised) {
        if (Math.abs(wrap180(gunYaw - alignedYaw)) <= REALIGN_DEG) return R_NONE;
        return raised ? R_LOWER : R_ALIGN;
    }

    /** Card 3.2: the mount / trunnion found {@code dy} blocks over the control cell is in the column. */
    public static boolean inColumn(int dy) {
        return dy >= COLUMN_MIN && dy <= COLUMN_MAX;
    }

    /** Card 3.2: the breech in reach ({@code horiz} from the axis, {@code up} above the carousel's top). */
    public static boolean inReach(double horiz, double up) {
        return horiz <= REACH_H && up <= REACH_UP;
    }

    /** Card 3.2 / invariant 6: one autoloader per gun - first come; a gun already served by another (live one) is not bound. */
    public static boolean mayBind(boolean otherLive, boolean otherIsMe) {
        return !otherLive || otherIsMe;
    }

    /** Open mode, no crew choosing AP / HE: the wanted cassette the carousel turns least to; -1 none. {@code deg[u]}: its angle. */
    public static int nearestCell(boolean[] wanted, double[] deg, double from) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int u = 0; u < Math.min(wanted.length, deg.length); u++) {
            if (!wanted[u]) continue;
            double d = Math.abs(wrap180(deg[u] - from));
            if (d < bd - 1e-9) {
                bd = d;
                best = u;
            }
        }
        return best;
    }
}
