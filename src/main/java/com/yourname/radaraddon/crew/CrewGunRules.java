package com.yourname.radaraddon.crew;

/**
 * CREW-P3 (card 3.1): the gunner rules, pure (no Minecraft, no ground-AI classes; offline-tested by tools/ai/test_crew_rules.py).
 * <ul>
 *   <li>{@link #controlRank} / {@link #pick}: one hand on the gun per vehicle - the player in the gunner's seat, then commander,
 *       driver, anybody else; equal ranks: who sat down first;</li>
 *   <li>{@link #shift}: in a crew seat Shift tapped (released within {@link #SHIFT_HOLD_TICKS}) = gun sight on / off, held that
 *       long = get off (PL-020 Q6);</li>
 *   <li>{@link #decide}: AI or a player's own hands on the gun win, then a live gunner is needed;</li>
 *   <li>{@link #aimPoint}: the sight line → the point the gun lays on (the hit, else {@link #AIM_FAR} along the line);</li>
 *   <li>{@link #fireWindow}: a trigger press waits up to {@link #FIRE_WINDOW} ticks for the gun to be laid and loaded;</li>
 *   <li>{@link #ammoToggle}: the next round's kind switches only to a kind the vehicle carries;</li>
 *   <li>CREW-P3S: {@link #steer} (manual traverse in the mount's own angles), {@link #localToWorld} / {@link #worldToLocal}
 *       (through the ship's attitude), {@link #manualAim} / {@link #layPoint} (by hand: the zero range along the sight line),
 *       {@link #sens} / {@link #mag} (Ctrl + wheel / wheel).</li>
 * </ul>
 * Top-level.
 */
public final class CrewGunRules {
    private CrewGunRules() {}

    /** Shift held this many ticks (0.6 s) = get off; released sooner = a tap. */
    public static final int SHIFT_HOLD_TICKS = 12;
    /** A trigger press stays pending this many ticks (2 s). */
    public static final int FIRE_WINDOW = 40;
    /**
     * An intent older than this many ticks (1 s) is stale: the sight is treated as closed. Closing the sight sends its own
     * packet; this only covers a client that stopped sending (container 11-18: a 4-tick window released the gun on a client
     * hitch right after the sight opened).
     */
    public static final int INTENT_FRESH = 20;
    /** Sight line that hits nothing: the gun lays on the point this far along it (blocks; inside the gun's reach). */
    public static final double AIM_FAR = 300;
    /** Longest sight ray (blocks). */
    public static final double AIM_RAY = 600;

    public static final int SHIFT_NONE = 0, SHIFT_TAP = 1, SHIFT_HOLD = 2;

    /** Gun states (also the status packet's {@code state} byte; append only). */
    public static final int GUN = 0, NO_GUN = 1, AI_OWNED = 2, HAND_OWNED = 3, NO_GUNNER = 4, IDLE = 5, TAOV_OWNED = 6, CAMPAIGN_OWNED = 7;

    /** Who holds the gun besides the crew (CrewGunBackend.owner). */
    public static final int OWNER_FREE = 0, OWNER_AI = 1, OWNER_HAND = 2, OWNER_TAOV = 3, OWNER_CAMPAIGN = 4;

    /** Who aims: by the seat role of the player (CrewSeatAssign.ROLE_*: 0 driver, 1 gunner, 2 commander). */
    public static int controlRank(int role) {
        return role == CrewSeatAssign.ROLE_GUNNER ? 0 : role == CrewSeatAssign.ROLE_COMMANDER ? 1 : role == CrewSeatAssign.ROLE_DRIVER ? 2 : 3;
    }

    /** Index of the player who aims among candidates (lowest rank, then earliest seated); -1 if none. */
    public static int pick(int[] ranks, long[] seatedSince) {
        int best = -1;
        for (int i = 0; i < ranks.length; i++) {
            if (best < 0 || ranks[i] < ranks[best] || ranks[i] == ranks[best] && seatedSince[i] < seatedSince[best]) best = i;
        }
        return best;
    }

    /**
     * CREW-P3T (card 3.2, user 11-18 Q-T2): of the occupied crew seats {x, y, z} (shipyard), the one a ship's gun is chosen from -
     * the sight's controller's ({@code ctl}); none open: the last controller's while he still sits ({@code last}); else the
     * first seat in shipyard order (y, z, x). -1: no seat.
     */
    public static int gunSeat(int ctl, int last, int[][] seats) {
        if (seats == null || seats.length == 0) return -1;
        if (ctl >= 0 && ctl < seats.length) return ctl;
        if (last >= 0 && last < seats.length) return last;
        int best = 0;
        for (int i = 1; i < seats.length; i++) {
            int[] a = seats[i], b = seats[best];
            if (a[1] != b[1] ? a[1] < b[1] : a[2] != b[2] ? a[2] < b[2] : a[0] < b[0]) best = i;
        }
        return best;
    }

    /**
     * Shift this tick: {@code heldTicks} = how many ticks it has been down (counting this one if down), {@code released} = it
     * went up this tick. Held to {@link #SHIFT_HOLD_TICKS} → HOLD (once, on that tick); released before → TAP.
     */
    public static int shift(int heldTicks, boolean released) {
        if (released) return heldTicks > 0 && heldTicks < SHIFT_HOLD_TICKS ? SHIFT_TAP : SHIFT_NONE;
        return heldTicks == SHIFT_HOLD_TICKS ? SHIFT_HOLD : SHIFT_NONE;
    }

    /** May vanilla Shift take this rider off a crew seat now? Only once held {@link #SHIFT_HOLD_TICKS}. */
    public static boolean shiftMayDismount(int heldTicks) {
        return heldTicks >= SHIFT_HOLD_TICKS;
    }

    /**
     * The gun's state for the crew. {@code playerGunner}: a player sits in the vehicle's gunner seat. User 11-18 Q9: he takes
     * the gun from our AI (OWNER_AI: AI core / GV fire control / campaign, quieted through the back end's take); a player's own
     * hands (scope) and a TAOV cannon controller are never taken over; with only NPCs in the gunner seat the AI keeps it.
     */
    public static int decide(boolean gunPresent, int owner, boolean gunnerAlive, boolean controllerPresent, boolean playerGunner) {
        if (!gunPresent) return NO_GUN;
        if (owner == OWNER_HAND) return HAND_OWNED;
        if (owner == OWNER_TAOV) return TAOV_OWNED;
        if (owner == OWNER_CAMPAIGN) return CAMPAIGN_OWNED;          // user 11-18: a campaign unit's gun is never taken over
        if (owner == OWNER_AI && !playerGunner) return AI_OWNED;
        if (!gunnerAlive) return NO_GUNNER;
        return controllerPresent ? GUN : IDLE;
    }

    /** World-frame unit direction of a line of sight (deg, MC: yaw = atan2(-x, z), pitch positive down); null if not finite. */
    public static double[] dir(double yawDeg, double pitchDeg) {
        if (!Double.isFinite(yawDeg) || !Double.isFinite(pitchDeg)) return null;
        double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
        double c = Math.cos(p);
        return new double[]{-Math.sin(y) * c, -Math.sin(p), Math.cos(y) * c};
    }

    /**
     * The point the gun lays on: {@code origin + dir·hitDist} when the sight ray hit something ({@code hitDist} finite, ≥ 0),
     * else {@code origin + dir·AIM_FAR}. Null on a non-finite origin / direction.
     */
    public static double[] aimPoint(double[] origin, double[] dir, double hitDist) {
        if (origin == null || dir == null || origin.length < 3 || dir.length < 3) return null;
        for (int i = 0; i < 3; i++) if (!Double.isFinite(origin[i]) || !Double.isFinite(dir[i])) return null;
        double n = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
        if (!(n > 1e-9)) return null;
        double d = Double.isFinite(hitDist) && hitDist >= 0 ? hitDist : AIM_FAR;
        return new double[]{origin[0] + dir[0] / n * d, origin[1] + dir[1] / n * d, origin[2] + dir[2] / n * d};
    }

    /** Fire-window step results. */
    public static final int FW_NONE = 0, FW_WAIT = 1, FW_FIRE = 2, FW_EXPIRED = 3;

    /**
     * One tick of the trigger: {@code pendingSince} = the tick the pending press began (Long.MIN_VALUE = none). A pending press
     * fires the first tick the gun is {@code ready}; after {@link #FIRE_WINDOW} ticks it expires.
     */
    public static int fireWindow(long pendingSince, long now, boolean ready) {
        if (pendingSince == Long.MIN_VALUE) return FW_NONE;
        if (now - pendingSince > FIRE_WINDOW) return FW_EXPIRED;
        return ready ? FW_FIRE : FW_WAIT;
    }

    /** A counter (fire / ammo press) changed since the last one seen: a new press. */
    public static boolean pressed(int seen, int now) {
        return seen != now;
    }

    /** Why the gun would not fire now (status packet {@code reason} byte, lang key {@code crew.radaraddon.gun_why.<n>}; append only). */
    public static final int R_NONE = 0, R_LAYING = 1, R_RELOADING = 2, R_REACH = 3, R_HULL = 4, R_NO_AMMO = 5, R_DAMAGED = 6, R_NO_GUN = 7, R_OTHER = 8,
            R_NO_HE = 9, R_BREECH = 10, R_MAG_EMPTY = 11,
            /** CREW-L1: the carousel autoloader is loading (its ~7 s cycle; the gun at the loading angle). */
            R_AUTOLOAD = 12, R_NO_LOCK = 13, R_NO_TARGET = 14, R_INCOMPLETE = 15, R_FUEL = 16;

    /**
     * The fire control's own reason (GroundGunnery.blockReason, English) → a reason index. Running dry is read from the rounds
     * aboard (CrewAmmoStore counts), not from the fire control (its magazine is unlimited for the crew, card review 8.2 H6): an
     * empty / loading gun with HE chosen and no HE reads "no HE", with nothing to load at all "no ammo".
     */
    public static int reason(String why, boolean loaded, boolean wantHe, int ap, int he, int carts) {
        if (why == null || why.isEmpty()) return R_NONE;
        boolean loading = !loaded && (why.equals("reloading") || why.equals("out of ammo"));
        if (loading && (carts <= 0 || ap + he <= 0)) return R_NO_AMMO;
        if (loading && wantHe && he <= 0) return R_NO_HE;
        return switch (why) {
            case "laying", "no target" -> R_LAYING;
            case "reloading" -> R_RELOADING;
            case "out of reach", "above elevation limit", "below depression limit" -> R_REACH;
            case "hull rolling" -> R_HULL;
            case "out of ammo" -> R_NO_AMMO;
            case "gun damaged" -> R_DAMAGED;
            case "no turret", "turret position not in the world" -> R_NO_GUN;
            default -> R_OTHER;
        };
    }

    /**
     * Card review 8.1 B1: the crew holds (reads or writes through) the turret mount only in these states - the gun is the
     * crew's (no AI, nobody's own hands) and a session is on; in every other state its reads go the side-effect-free way.
     */
    /**
     * Code review r2 / single writer (user 11-18 Q9): the crew holds the gun from tick {@code takenAt}; on that tick it only takes
     * the lease (the AI may still have written this tick, whichever event ran first), it writes the mount from the next one.
     */
    public static boolean mayWrite(long takenAt, long now) {
        return takenAt != Long.MIN_VALUE && now > takenAt;
    }

    /**
     * Which gun back end lays a ship's gun (one writer per gun): the one already laying it while it still has the gun ({@code
     * current}), else the first in registration order (highest priority first) that has it; -1 = none.
     */
    public static int pickIndex(int current, boolean[] presentInOrder) {
        if (current >= 0 && current < presentInOrder.length && presentInOrder[current]) return current;
        for (int i = 0; i < presentInOrder.length; i++) if (presentInOrder[i]) return i;
        return -1;
    }

    /** Code review r1 H1: ticks a TAOV controller scan is kept - 20, only 2 while the crew lays the gun. */
    public static final long OWNER_TICKS = 20, OWNER_TICKS_LAYING = 2;

    public static long ownerCacheTicks(boolean laying) {
        return laying ? OWNER_TICKS_LAYING : OWNER_TICKS;
    }

    public static boolean holdsMount(int state) {
        return state == GUN || state == IDLE;
    }

    /**
     * Laying stopped, going from {@code was} to {@code now}: stop the mount (zero speed) only while the gun stays the crew's -
     * the gunner died, the sight closed, nobody aims; when the AI or a player's own hands took it (or it is gone) the new
     * writer is writing and the crew must not (TK-018 #6).
     */
    public static boolean stopOnRelease(int now) {
        return now == NO_GUNNER || now == IDLE;
    }

    /** R pressed: the kind the next round should be - switched only if the vehicle carries the other kind. */
    public static boolean ammoToggle(boolean wantHe, int ap, int he) {
        if (wantHe) return ap > 0 ? false : true;
        return he > 0;
    }

    // ---------------- CREW-P3S: manual traverse and the T0 gun scope (card 3.1, review M2' / M4')

    /** Manual traverse keys (bit mask): W raises, S lowers the gun, A / D traverse left / right. */
    public static final int K_UP = 1, K_DOWN = 2, K_LEFT = 4, K_RIGHT = 8;
    /** Traverse sensitivity, degrees per tick (the gun scope's own: CannonScopeClientController steerSens, card 3.0 S2). */
    public static final double SENS_DEFAULT = 0.4, SENS_MIN = 0.05, SENS_MAX = 4.0, SENS_STEP = 0.05;
    /** Scope zoom step on the wheel (CannonScopeSettings.MAG_STEP). */
    public static final double MAG_STEP = 0.5;
    /**
     * Manual mode with the zero range at 0 (the scope's default, or no scope): the line of sight and the barrel are made to
     * cross this far out (blocks; the first range step of CannonScopeBallistics) - a point at the sight itself cannot be laid on.
     */
    public static final double MANUAL_MIN_RANGE = 50;

    /**
     * One tick of manual traverse (review M2'): in the MOUNT's own angles (deg; yaw MC convention in the ship frame, pitch up
     * positive), each key held moves {@code sens} degrees; the pitch stays within the mount's {@code [pitchMin, pitchMax]}
     * (unknown = ±90, the gun's own law clamps the rest). The world line of sight comes from these angles through the ship's
     * attitude ({@link #localToWorld}) every tick, so a tilted hull never stops the gun early. Null on a non-finite input.
     */
    public static double[] steer(double yaw, double pitch, int keys, double sens, double pitchMin, double pitchMax) {
        if (!Double.isFinite(yaw) || !Double.isFinite(pitch)) return null;
        double s = Double.isFinite(sens) ? Math.max(SENS_MIN, Math.min(SENS_MAX, sens)) : SENS_DEFAULT;
        double lo = Double.isFinite(pitchMin) ? pitchMin : -90, hi = Double.isFinite(pitchMax) ? pitchMax : 90;
        if (lo > hi) {
            double t = lo;
            lo = hi;
            hi = t;
        }
        double dy = ((keys & K_RIGHT) != 0 ? s : 0) - ((keys & K_LEFT) != 0 ? s : 0);
        double dp = ((keys & K_UP) != 0 ? s : 0) - ((keys & K_DOWN) != 0 ? s : 0);
        double p = Math.max(lo, Math.min(hi, pitch + dp));
        return new double[]{wrap(yaw + dy), p};
    }

    /** Ctrl + wheel: the traverse sensitivity one step up ({@code dir > 0}) or down, on the 0.05 grid, within 0.05..4.0. */
    public static double sens(double current, int dir) {
        double c = Double.isFinite(current) ? current : SENS_DEFAULT;
        double next = Math.round((c + Integer.signum(dir) * SENS_STEP) / SENS_STEP) * SENS_STEP;
        return Math.max(SENS_MIN, Math.min(SENS_MAX, next));
    }

    /** The wheel on the scope: magnification one step up / down, kept within {@code [magMin, magMax]}. */
    public static double mag(double current, int dir, double magMin, double magMax) {
        double lo = Double.isFinite(magMin) ? magMin : 1, hi = Double.isFinite(magMax) ? Math.max(lo, magMax) : lo;
        double c = Double.isFinite(current) ? current : lo;
        return Math.max(lo, Math.min(hi, c + Integer.signum(dir) * MAG_STEP));
    }

    /**
     * Mount-local angles (yaw MC convention in the ship frame, pitch up positive) → the world line of sight as MC angles
     * {yaw, pitch positive down}. {@code basis}: the ship's local x, y, z axes in the world, 9 numbers (x0 x1 x2 y0 y1 y2 z0
     * z1 z2; normalised here - a scaled ship is fine). Null on a bad input.
     */
    public static double[] localToWorld(double yaw, double pitch, double[] basis) {
        double[] l = localDir(yaw, pitch);
        double[][] b = axes(basis);
        if (l == null || b == null) return null;
        double[] w = new double[3];
        for (int i = 0; i < 3; i++) w[i] = b[0][i] * l[0] + b[1][i] * l[1] + b[2][i] * l[2];
        return worldAngles(w);
    }

    /** The inverse of {@link #localToWorld}: world MC angles → mount-local {yaw, pitch up positive}. Null on a bad input. */
    public static double[] worldToLocal(double yawMc, double pitchMc, double[] basis) {
        double[] w = dir(yawMc, pitchMc);
        double[][] b = axes(basis);
        if (w == null || b == null) return null;
        double[] l = new double[3];
        for (int i = 0; i < 3; i++) l[i] = b[i][0] * w[0] + b[i][1] * w[1] + b[i][2] * w[2];
        return localAngles(l);
    }

    /** Unit direction of mount-local angles (yaw MC convention, pitch up positive) in the ship frame; null if not finite. */
    public static double[] localDir(double yaw, double pitch) {
        if (!Double.isFinite(yaw) || !Double.isFinite(pitch)) return null;
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch), c = Math.cos(p);
        return new double[]{-Math.sin(y) * c, Math.sin(p), Math.cos(y) * c};
    }

    /** A ship-frame direction → mount-local {yaw, pitch up positive}; null on a zero / non-finite vector. */
    public static double[] localAngles(double[] d) {
        if (d == null || d.length < 3 || !Double.isFinite(d[0] + d[1] + d[2])) return null;
        double h = Math.sqrt(d[0] * d[0] + d[2] * d[2]);
        if (!(h + Math.abs(d[1]) > 1e-9)) return null;
        return new double[]{Math.toDegrees(Math.atan2(-d[0], d[2])), Math.toDegrees(Math.atan2(d[1], h))};
    }

    /** A world direction → MC angles {yaw = atan2(-x, z), pitch positive down}; null on a zero / non-finite vector. */
    public static double[] worldAngles(double[] w) {
        if (w == null || w.length < 3 || !Double.isFinite(w[0] + w[1] + w[2])) return null;
        double h = Math.sqrt(w[0] * w[0] + w[2] * w[2]);
        if (!(h + Math.abs(w[1]) > 1e-9)) return null;
        return new double[]{Math.toDegrees(Math.atan2(-w[0], w[2])), Math.toDegrees(Math.atan2(-w[1], h))};
    }

    private static double[][] axes(double[] basis) {
        if (basis == null || basis.length < 9) return null;
        double[][] b = new double[3][3];
        for (int a = 0; a < 3; a++) {
            double n = 0;
            for (int i = 0; i < 3; i++) {
                double v = basis[a * 3 + i];
                if (!Double.isFinite(v)) return null;
                b[a][i] = v;
                n += v * v;
            }
            n = Math.sqrt(n);
            if (!(n > 1e-9)) return null;
            for (int i = 0; i < 3; i++) b[a][i] /= n;
        }
        return b;
    }

    /** Degrees into (-180, 180]. */
    public static double wrap(double deg) {
        double d = deg % 360.0;
        if (d > 180) d -= 360;
        else if (d <= -180) d += 360;
        return d;
    }

    /**
     * Manual mode's lay point (review M4', 8.7 / 8.8 N1): {@code origin + dir·rangeZero} - the gun's own fire control solves it,
     * so the barrel sits the zero range's elevation above the line of sight whatever is under the cross (no correction from the
     * range there). A zero range of 0 (unset) crosses at {@link #MANUAL_MIN_RANGE}. Null on a non-finite origin / direction.
     */
    public static double[] manualAim(double[] origin, double[] dir, double rangeZero) {
        double r = Double.isFinite(rangeZero) && rangeZero > 0 ? rangeZero : MANUAL_MIN_RANGE;
        return aimPoint(origin, dir, Math.max(r, MANUAL_MIN_RANGE));
    }

    /** The zero range manual mode actually lays for (what the sight's marks are drawn against). */
    public static int manualZero(int rangeZero) {
        return (int) Math.max(rangeZero, MANUAL_MIN_RANGE);
    }

    /**
     * The point the gun lays on this tick: manual traverse → {@link #manualAim} (the range under the cross is not used); mouse
     * aim → {@link #aimPoint} on the sight ray's hit (P3).
     */
    public static double[] layPoint(boolean manual, double[] origin, double[] dir, double hitDist, double rangeZero) {
        return manual ? manualAim(origin, dir, rangeZero) : aimPoint(origin, dir, hitDist);
    }

    // ---- CREW-P3S, user 11-18 "两种都要" (card 3.4): the T0 scope's zero range from the crew view (X + wheel) and from the item

    /** {@code CrewGunZeroPacket} targets: the scope on the crew's gun (crew view) / the T0 scope item in a hand (its screen). */
    public static final int ZT_GUN = 0, ZT_HAND = 1;
    /** Zero range change verdicts (log / the refusal's message key {@code crew.radaraddon.scope_zero_why.<n>}; append only). */
    public static final int Z_OK = 0, Z_NO_SEAT = 1, Z_NO_SESSION = 2, Z_NOT_GUNNER = 3, Z_NO_SCOPE = 4, Z_RATE = 5, Z_TARGET = 6,
            Z_NOT_T0 = 7;
    /** Zero range packets accepted per player per tick (both targets; a fast wheel gives a few per tick, the rest dropped). */
    public static final int ZERO_PER_TICK = 4;
    /** The client's own last request is its base for the next wheel step this many ticks, unless the server's optics show it. */
    public static final int ZERO_PENDING_TICKS = 20;

    /** The zero range written: 0..{@link CrewGunOptics#RANGE_MAX} (the scope's own clamp, CannonScopeBallistics). */
    public static int zeroValue(int rangeZero) {
        return Math.max(0, Math.min(CrewGunOptics.RANGE_MAX, rangeZero));
    }

    /**
     * Who may change the zero of the scope on the crew's gun: a player in one of our crew seats on that ship, whose gun session
     * lays it ({@link #GUN}) with him at the sight - the one whose sight lays the gun. The scope itself (a T0 scope on that mount) is
     * the back end's check.
     */
    public static int zeroGun(boolean seatedOnShip, boolean session, int state, boolean atSight) {
        if (!seatedOnShip) return Z_NO_SEAT;
        if (!session) return Z_NO_SESSION;
        if (state != GUN || !atSight) return Z_NOT_GUNNER;
        return Z_OK;
    }

    /** Packets this tick from one player (counted before this one): over {@link #ZERO_PER_TICK} → {@link #Z_RATE}. */
    public static int zeroRate(int countedThisTick) {
        return countedThisTick >= ZERO_PER_TICK ? Z_RATE : Z_OK;
    }

    /**
     * The client's base for the next X + wheel step: its own last request while that is younger than {@link #ZERO_PENDING_TICKS}
     * and not yet in the optics (two notches within a tick go 250 → 300 → 350, not 300 twice), else the optics' zero.
     */
    public static int zeroBase(int opticsZero, int pending, long pendingAt, long now) {
        return pending >= 0 && pending != opticsZero && now - pendingAt >= 0 && now - pendingAt < ZERO_PENDING_TICKS ? pending : opticsZero;
    }

    /** What the wheel does at the crew's sight (user 11-18 / review: Ctrl + wheel by hand stays the traverse speed). */
    public static final int W_ZOOM = 0, W_MAG = 1, W_SENS = 2, W_ZERO = 3;

    /**
     * Ctrl (manual traverse) → speed; X with a T0 scope → its zero range (the scope's own binding); with a scope → its
     * magnification; no scope → the P3 zoom.
     */
    public static int wheel(boolean ctrl, boolean x, boolean manual, boolean scope) {
        if (manual && ctrl) return W_SENS;
        if (x && scope) return W_ZERO;
        return scope ? W_MAG : W_ZOOM;
    }
}
