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
 *   <li>{@link #ammoToggle}: the next round's kind switches only to a kind the vehicle carries.</li>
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
    public static final int GUN = 0, NO_GUN = 1, AI_OWNED = 2, HAND_OWNED = 3, NO_GUNNER = 4, IDLE = 5;

    /** Who holds the gun besides the crew (CrewGunBackend.owner). */
    public static final int OWNER_FREE = 0, OWNER_AI = 1, OWNER_HAND = 2;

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

    public static int decide(boolean gunPresent, int owner, boolean gunnerAlive, boolean controllerPresent) {
        if (!gunPresent) return NO_GUN;
        if (owner == OWNER_AI) return AI_OWNED;
        if (owner == OWNER_HAND) return HAND_OWNED;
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
    public static final int R_NONE = 0, R_LAYING = 1, R_RELOADING = 2, R_REACH = 3, R_HULL = 4, R_NO_AMMO = 5, R_DAMAGED = 6, R_NO_GUN = 7, R_OTHER = 8;

    /**
     * The fire control's own reason (GroundGunnery.blockReason, English) → a reason index; with nothing to load aboard
     * ({@code ap + he == 0} or {@code carts == 0}) an empty / loading gun reads "no ammo" rather than "reloading".
     */
    public static int reason(String why, boolean loaded, int ap, int he, int carts) {
        if (why == null || why.isEmpty()) return R_NONE;
        boolean dry = ap + he <= 0 || carts <= 0;
        if (!loaded && dry && (why.equals("reloading") || why.equals("out of ammo"))) return R_NO_AMMO;
        return switch (why) {
            case "laying", "no target" -> R_LAYING;
            case "reloading" -> R_RELOADING;
            case "out of reach" -> R_REACH;
            case "hull rolling" -> R_HULL;
            case "out of ammo" -> R_NO_AMMO;
            case "gun damaged" -> R_DAMAGED;
            case "no turret", "turret position not in the world" -> R_NO_GUN;
            default -> R_OTHER;
        };
    }

    /** R pressed: the kind the next round should be - switched only if the vehicle carries the other kind. */
    public static boolean ammoToggle(boolean wantHe, int ap, int he) {
        if (wantHe) return ap > 0 ? false : true;
        return he > 0;
    }
}
