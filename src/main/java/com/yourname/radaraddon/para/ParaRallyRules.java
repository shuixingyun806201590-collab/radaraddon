package com.yourname.radaraddon.para;

/**
 * PA-3 (card 3.1 / 3.8): the landing gather's rules, pure (doubles, longs, arrays; no MC types: the offline tests compile this
 * class with javac). The glue ({@link ParaRally}, {@link ParaClimb}, {@link ParaFollowGoal}) samples the world read-only and
 * asks here. Top-level.
 */
public final class ParaRallyRules {
    private ParaRallyRules() {}

    /** Member phases; terminal = AT, LOST, DEAD, GONE. */
    public static final int AIR = 0, ROLL = 1, GATHER = 2, MOVE = 3, AT = 4, LOST = 5, DEAD = 6, GONE = 7;
    /** One path target at most this far (blocks); vanilla pathing does not plan much past its follow range (48). */
    public static final double LEG = 24;
    /** At the slot within this (card 3.8 M7). */
    public static final double AT_R = 0.8;
    /** Progress needed within STUCK_TICKS (ticked ticks only, card 3.8 H3-2). */
    public static final double PROGRESS = 1.0;
    public static final long STUCK_TICKS = 200, CUT_WAIT = 600, RALLY_KEEP = 6000;
    /** No progress toward a path target for this many ticked ticks: look for a wall to climb (card 3.8). */
    public static final long CLIMB_AFTER = 40;
    public static final int MIN_CLIMB = 2, MAX_CLIMB = 4;
    /** Climb: up per tick, into the wall per tick, the step onto the top (blocks). */
    public static final double CLIMB_UP = 0.15, CLIMB_IN = 0.05, CLIMB_STEP = 0.2;
    public static final double SLOT_GAP = 1.5, SLOT_R_MIN = 2.0, JOG = 1.2, WAKE = 8;
    public static final int MOVE_EVERY = 10;

    public static boolean terminal(int phase) {
        return phase == AT || phase == LOST || phase == DEAD || phase == GONE;
    }

    /** The stick is over: every member in a terminal phase (all dead counts too); an empty stick is over. */
    public static boolean done(int[] phases) {
        for (int p : phases) if (!terminal(p)) return false;
        return true;
    }

    /**
     * Flat ground (card 3.8 H2 / user 8.2-1): the block under the feet is solid with a full top face, not a liquid, not leaves;
     * the heightmap without leaves is within 1 of the feet (not up a tree: a leaf canopy is level by the plain heightmap); the
     * 8 neighbours' tops ({@code MOTION_BLOCKING}) within 1 (no cliff edge, no pit). On a VS deck the world block under the feet
     * is air and the heightmap is far below: not flat either (card re-review R1: no shipAt needed).
     */
    public static boolean flat(boolean solidTop, boolean liquid, boolean leaves, int feetY, int noLeavesY, int[] neighbourY) {
        if (!solidTop || liquid || leaves) return false;
        if (Math.abs(noLeavesY - feetY) > 1) return false;
        if (neighbourY == null) return false;
        for (int y : neighbourY) if (Math.abs(y - feetY) > 1) return false;
        return true;
    }

    /** The rally point: the earliest lander alive on flat ground (landedAt Long.MIN_VALUE = not down); -1 = none. */
    public static int pickRally(boolean[] alive, boolean[] flat, long[] landedAt) {
        int best = -1;
        for (int i = 0; i < landedAt.length; i++) {
            if (!alive[i] || !flat[i] || landedAt[i] == Long.MIN_VALUE) continue;
            if (best < 0 || landedAt[i] < landedAt[best]) best = i;
        }
        return best;
    }

    public static double slotRadius(int n) {
        return Math.max(SLOT_R_MIN, n * SLOT_GAP / (2 * Math.PI));
    }

    /** Slot k of n round the rally point: slot 0 behind it along the track (trackYaw: radians, MC yaw sense), the rest evenly. */
    public static double[] slot(int k, int n, double rx, double rz, double trackYaw) {
        double r = slotRadius(n), a = trackYaw + Math.PI + 2 * Math.PI * k / Math.max(1, n);
        return new double[]{rx - Math.sin(a) * r, rz + Math.cos(a) * r};
    }

    /** The next path target toward (tx, tz): the target itself within LEG, else the point LEG along the line. */
    public static double[] leg(double fx, double fz, double tx, double tz) {
        double dx = tx - fx, dz = tz - fz, d = Math.sqrt(dx * dx + dz * dz);
        if (d <= LEG || d == 0) return new double[]{tx, tz};
        return new double[]{fx + dx / d * LEG, fz + dz / d * LEG};
    }

    public static boolean arrived(double d) {
        return d <= AT_R;
    }

    /** The last APPROACH blocks he walks straight at his slot: a path ends anywhere in the slot's block (up to ~1.3 off). */
    public static final double APPROACH = 2.0;

    public static boolean finalApproach(double d) {
        return d > AT_R && d <= APPROACH;
    }

    /** Slots round the rally point: as many as the stick will have (some may still be in the air), at least its members. */
    public static int ringSize(int expected, int members) {
        return Math.max(1, Math.max(expected, members));
    }

    /** Closer than the best so far by PROGRESS: progress (the stuck clock starts over). */
    public static boolean improved(double best, double d) {
        return d <= best - PROGRESS;
    }

    /** Stuck: this many ticked ticks since the last progress. */
    public static boolean stuck(long tickedSinceProgress) {
        return tickedSinceProgress >= STUCK_TICKS;
    }

    /** Wall of this height with a standable top: climb it (2..4 blocks; user 8.2-2, also on land). */
    public static boolean climbable(int wallHeight, boolean topStandable) {
        return topStandable && wallHeight >= MIN_CLIMB && wallHeight <= MAX_CLIMB;
    }

    /** Give the climb up after this many ticked ticks. */
    public static long climbTimeout(int wallHeight) {
        return (long) Math.ceil(wallHeight / CLIMB_UP) + 20;
    }

    /** The owner jumped with this stick: his canopy came down after its first man left, and not long after it closed. */
    public static boolean ownerCounts(long ownerLandedAt, long firstExitAt, long doneAt) {
        if (ownerLandedAt == Long.MIN_VALUE || firstExitAt == Long.MIN_VALUE || ownerLandedAt < firstExitAt) return false;
        return doneAt < 0 || ownerLandedAt - doneAt <= RALLY_KEEP;
    }

    /** A paratrooper standing by (IDLE, not in a gather) follows again once his owner is on foot within WAKE. */
    public static boolean wake(boolean idle, boolean busy, boolean ownerOnFoot, double d) {
        return idle && !busy && ownerOnFoot && d <= WAKE;
    }

    /** Head-count groups (card 3.8 M1), exclusive, by priority. */
    public static final int G_DEAD = 0, G_CARRIER = 1, G_SEAT = 2, G_RALLY = 3, G_JUMPED = 4, G_AIR = 5, G_GROUND = 6, GROUPS = 7;

    public static int group(boolean dead, boolean carrier, boolean seated, boolean member, boolean jumped, boolean onGround) {
        if (dead) return G_DEAD;
        if (carrier) return G_CARRIER;
        if (seated) return G_SEAT;
        if (member) return G_RALLY;
        if (jumped) return G_JUMPED;
        return onGround ? G_GROUND : G_AIR;
    }

    public static boolean conserved(int n, int[] counts) {
        int sum = 0;
        for (int c : counts) sum += c;
        return sum == n;
    }

    /** H1: set IN_DOOR from JUMP_GAP - DOOR_MIN after the last jump (or at once for the first). */
    public static boolean doorStand(long now, long lastJumpAt, int jumpGap) {
        return lastJumpAt == Long.MIN_VALUE || now - lastJumpAt >= jumpGap - ParaJumpAct.DOOR_MIN_TICKS;
    }

    /** H1: he goes only after DOOR_MIN ticks in the door. */
    public static boolean doorGo(long now, long inDoorSince) {
        return inDoorSince != Long.MIN_VALUE && now - inDoorSince >= ParaJumpAct.DOOR_MIN_TICKS;
    }

    /** M3: HOOK_UP only from NONE, or from STAND_UP once it has played out. */
    public static boolean mayHookUp(byte act, long now, long since) {
        return act == ParaJumpAct.NONE || act == ParaJumpAct.STAND_UP && since != Long.MIN_VALUE && now - since >= ParaJumpPoses.STAND_UP_TICKS;
    }

    /** M2: the act a sweep leaves (NONE where nothing holds it any more). */
    public static byte sweep(byte act, boolean jumpOrder, boolean onCarrier, boolean rollOrGather, boolean climbing) {
        if ((act == ParaJumpAct.STAND_UP || act == ParaJumpAct.HOOK_UP || act == ParaJumpAct.IN_DOOR) && !(jumpOrder && onCarrier)) return ParaJumpAct.NONE;
        if ((act == ParaJumpAct.LAND_ROLL || act == ParaJumpAct.GATHER) && !rollOrGather) return ParaJumpAct.NONE;
        if (act == ParaJumpAct.CLIMB && !climbing) return ParaJumpAct.NONE;
        return act;
    }

    /** H3-3: a stick none of whose members has been ticked for RALLY_KEEP closes (members keep their saved IDLE). */
    public static boolean stale(long lastTickedAt, long now) {
        return lastTickedAt != Long.MIN_VALUE && now - lastTickedAt > RALLY_KEEP;
    }

    /** Code review 8.4 M2: what a landing event (LANDED / CUT) does to a member still in the air. */
    public static final int LAND_ROLL = 0, LAND_WAIT = 1, LAND_DEAD = 2;

    /**
     * {@code jumperKnown}: the event carries the entity (a CUT can come with him already out of this level - then step() looks
     * him up: found on the ground he gathers, really dead he is DEAD; before the fix he was marked DEAD here). Known and dead:
     * DEAD. LANDED: the roll. CUT: no roll, he waits to be on the ground.
     */
    public static int onLanding(boolean jumperKnown, boolean alive, boolean landedOutcome) {
        if (!jumperKnown) return LAND_WAIT;
        if (!alive) return LAND_DEAD;
        return landedOutcome ? LAND_ROLL : LAND_WAIT;
    }

    // ------------------------------------------------------------------ user 11-18: the owner jumped -> rally at his point

    /** Where the rally point comes from: the first lander on flat ground (owner stayed aboard), or the owner (he jumped). */
    public static final int RALLY_FIRST = 0, RALLY_OWNER = 1;
    /** The owner stands steady this many ticks running (on the ground, out of liquid, on flat ground) before his point counts. */
    public static final int STEADY_TICKS = 20;
    /** The owner who jumped gone (dead, logged out, another level) this long: back to the first flat lander. */
    public static final int OWNER_GONE_TICKS = 200;
    /** Walking towards the owner before his point is fixed: they stop this close to him (no crowding). */
    public static final double OWNER_NEAR = 6.0;

    /**
     * User 11-18: "the owner jumped -> gather at the owner's landing point; the ones down first walk to him; the owner did not
     * jump -> the first lander on flat ground as before". He jumped = seen under a canopy (or landed) after the stick's first exit
     * while its gather is open.
     */
    public static int rallyFrom(boolean ownerJumped) {
        return ownerJumped ? RALLY_OWNER : RALLY_FIRST;
    }

    /** The owner's steady count this tick: on the ground, out of liquid, on flat ground -> +1, else back to 0. */
    public static int steady(int ticks, boolean onGround, boolean inLiquid, boolean flat) {
        return onGround && !inLiquid && flat ? ticks + 1 : 0;
    }

    /**
     * His point is fixed now: he landed on flat ground (his landing point), or - landed in water / a tree / on a ship - he has
     * since stood steady {@link #STEADY_TICKS} running (the point where he first stood steady).
     */
    public static boolean ownerRallyNow(boolean landedFlat, int steadyTicks) {
        return landedFlat || steadyTicks >= STEADY_TICKS;
    }

    /**
     * Code review 8.5 N2: down but never steady this long (on a ship's deck, a slope, in water, on a horse or a boat) - his
     * point is taken where he is then (a spot to stand on near him), so the gather always closes. Only ticks he is there,
     * off his canopy, and his position entity-ticking count.
     */
    public static final int OWNER_UNSTEADY_MAX = 600;

    /** The owner's not-yet-steady count this tick (see {@link #OWNER_UNSTEADY_MAX}). */
    public static int unsteady(int ticks, boolean underCanopy, boolean ticking) {
        return !underCanopy && ticking ? ticks + 1 : ticks;
    }

    /** Give up waiting for the owner to stand steady: take his point where he is now. */
    public static boolean ownerGiveUp(int unsteadyTicks) {
        return unsteadyTicks >= OWNER_UNSTEADY_MAX;
    }
}
