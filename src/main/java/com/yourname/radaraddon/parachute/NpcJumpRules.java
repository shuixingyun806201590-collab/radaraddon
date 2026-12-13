package com.yourname.radaraddon.parachute;

/**
 * PC-7 (PL-021, the paratrooper NPCs): a non-player jumper's static line, a tick at a time, as numbers - the same rules as
 * the player's (StaticLineHooks), put together in the same order from the same StaticLineMath functions, so the NPC path
 * can be tested on the real class. Pure (offline tests through javac). Top-level class.
 */
public final class NpcJumpRules {
	private NpcJumpRules() {}

	/** Hooked: stay hooked, come off the cable, or out of the door - the pack armed. */
	public static final int KEEP = 0, UNHOOK = 1, ARM = 2;
	/** Armed: falling free, the arming dropped, or open the pack now. */
	public static final double TROOPER_DROP = 12.0, TROOPER_AGL = 80.0;

    public static double probeRange(boolean trooper, double speed) {
        return Math.max(trooper ? TROOPER_AGL : 0, StaticLineMath.safeHeight(speed)) + 4;
    }

    public static int falling(boolean sameDim, boolean riding, boolean onGround, boolean inFluid, boolean packWorn,
                              double drop, double groundBelow, double speed, boolean canDeploy, boolean trooper) {
        int normal = falling(sameDim, riding, onGround, inFluid, packWorn, drop, groundBelow, speed, canDeploy);
        if (normal != FALL || !trooper || !canDeploy) return normal;
        return drop >= TROOPER_DROP || groundBelow <= TROOPER_AGL ? OPEN : FALL;
    }

    public static final int FALL = 0, DISARM = 1, OPEN = 2;
	/** Reload: nothing, hook again, armed again, open at once. */
	public static final int RESUME_NONE = 0, RESUME_HOOK = 1, RESUME_ARM = 2, RESUME_OPEN = 3;
	/** The saved phases (Forge persistent data "radaraddon_jump" / "Phase"). */
	public static final int PHASE_HOOKED = 1, PHASE_ARMED = 2;

	/**
	 * Ticks a jumper counts as still on the cable's ship after he last stood on it: VS reports the deck contact a tick
	 * late in a level's tick end (Fable PC-7 card r1 #3, to be shown in game) - a one-tick gap must not unhook him.
	 */
	public static final int SHIP_GRACE = 5;
	/** VS gives a ship's point velocity per second; a tick is a twentieth. */
	public static final double TICKS_PER_SECOND = 20.0;
	/**
	 * Ticks after he last stood on the aircraft that VS still carries him (PL-021 R15: about 20): armed within them he
	 * takes the aircraft's speed when the drag is cleared; later he already has his own (Fable code r1 #7, to be shown by
	 * PA-0 S6).
	 */
	public static final int EXIT_WINDOW = 20;

	/**
	 * Under him at least this clear (blocks, down to the first deck or ground) when he is off the aircraft's deck: he has
	 * left it, not hopped in the cabin (PA-0 S6, CREW 11-17: carried by VS until the line arms he hangs outside the door).
	 */
	public static final double EXIT_CLEAR = 3.0;

	/**
	 * He has left the aircraft: off the deck, on the cable's ship lately (onCableShip), and nothing under him within
	 * EXIT_CLEAR (a hop in the cabin has its floor under it). Not a number under him: no.
	 */
	public static boolean leftAircraft(boolean onGround, boolean onShipLately, double groundBelow) {
		return !onGround && onShipLately && groundBelow > EXIT_CLEAR;
	}

	/** Out of the door {@code ticksOffShip} after he last stood on the aircraft: he takes its speed with him. */
	public static boolean inheritsShipSpeed(long ticksOffShip) {
		return ticksOffShip >= 0 && ticksOffShip <= EXIT_WINDOW;
	}

	/**
	 * One tick of a hooked NPC: the pack off or riding - off the cable; StaticLineMath.unhooks - off; StaticLineMath.opens -
	 * out of the door, the pack armed; else he stays hooked.
	 */
	public static int hooked(boolean packWorn, boolean riding, double dist, boolean onGround, int airborne, double belowDeck,
			boolean canDeploy, boolean onCableShip) {
		if (!packWorn || riding) {
			return UNHOOK;
		}
		if (StaticLineMath.unhooks(dist, onGround, onCableShip)) {
			return UNHOOK;
		}
		return StaticLineMath.opens(dist, airborne, belowDeck, canDeploy, onCableShip) ? ARM : KEEP;
	}

	/**
	 * One tick of an armed NPC: another level, riding (a canopy already), on the ground, in water or lava, or the pack off -
	 * the arming is dropped; StaticLineMath.opensFree - open now; else he falls on. Not a number: he falls on.
	 */
	public static int falling(boolean sameDim, boolean riding, boolean onGround, boolean inFluid, boolean packWorn,
			double drop, double groundBelow, double speed, boolean canDeploy) {
		if (!sameDim || riding || onGround || inFluid || !packWorn) {
			return DISARM;
		}
		return StaticLineMath.opensFree(drop, groundBelow, speed, canDeploy) ? OPEN : FALL;
	}

	/**
	 * How far under the last deck he stood on he is (blocks): deck known - its height less his; unknown - 0 (he has not
	 * stood on one since hooking up), except when he was hooked again in the air when read back (Fable code r2 R1): then
	 * he is taken as under it, so past the line's length he arms (in the cabin, within the line, he does not; once he
	 * stands on the deck it is known again).
	 */
	public static double belowDeck(boolean deckKnown, double deckY, double feetY, boolean resumedInAir) {
		if (deckKnown) {
			return deckY - feetY;
		}
		return resumedInAir ? Double.POSITIVE_INFINITY : 0.0;
	}

	/**
	 * PA-2 (11-18): how far under the door he counts once he has left the aircraft - the more of his drop under its deck
	 * in the cable's frame ({@code belowInFrame}) and his drop in the world since he left ({@code exitY - y}). An aircraft
	 * going down faster than he falls keeps him above its sill in its own frame, so only the world sees him fall: the line
	 * never armed and the canopy opened 9 blocks over the ground (PA-2 dive run). Level, the two are the same; climbing,
	 * the frame's is the more. Not left yet ({@code exitY} not a number): the frame's alone.
	 */
	public static double belowAfterExit(double belowInFrame, double exitY, double y) {
		if (!Double.isFinite(exitY) || !Double.isFinite(y)) {
			return belowInFrame;
		}
		return Math.max(belowInFrame, exitY - y);
	}

	/**
	 * PA-3 (CREW 11-18, TK-019 7c): his static line is {@code lost} (its cable, the cable's ship or the cable's chunk gone,
	 * e.g. the aircraft deleted in flight) - arm the pack as at the door instead of letting him off with nothing to open, if
	 * he is in the air outside the aircraft: out of the door, or nothing under him within {@link #EXIT_CLEAR} (the aircraft
	 * gone from around him). On a deck or a floor, riding, or a pack that cannot open: no (he just comes off the line).
	 */
	public static boolean armsOnLostLine(boolean lost, boolean onGround, boolean riding, boolean canOpen, boolean exited, double groundBelow) {
		return lost && !onGround && !riding && canOpen && (exited || groundBelow > EXIT_CLEAR);
	}

	/** Ticks between tries to open a pack whose seat was refused (Fable code r2 R2: not a canopy spawned every tick). */
	public static final int PULL_RETRY = 5;

	/** On the cable's ship: standing on it now, or within SHIP_GRACE ticks of it (never: a negative count). */
	public static boolean onCableShip(boolean nowOnIt, long ticksSinceOnIt) {
		return nowOnIt || ticksSinceOnIt >= 0 && ticksSinceOnIt <= SHIP_GRACE;
	}

	/**
	 * Out of the door (PL-021 R15): VS stops carrying him, so he takes the aircraft's speed at the door with him - his own
	 * velocity (blocks a tick) plus the ship's point velocity (blocks a second) in ticks. A non-finite ship value counts 0.
	 */
	public static double[] exitVelocity(double ownX, double ownY, double ownZ, double shipX, double shipY, double shipZ) {
		return new double[] {ownX + perTick(shipX), ownY + perTick(shipY), ownZ + perTick(shipZ)};
	}

	private static double perTick(double perSecond) {
		return Double.isFinite(perSecond) ? perSecond / TICKS_PER_SECOND : 0.0;
	}

	/**
	 * A jumper read back from a save or a reloaded chunk with a saved phase (PL-021 R11): riding - nothing (vanilla
	 * brought the canopy back with him); on the ground - hooked with the cable there: hook again, else nothing; in the air
	 * - armed: armed again (his free fall goes on from the saved exit); hooked: within the line of his cable (saved in
	 * mid-step in the cabin, Fable code r1 #8) hook again, else open at once (out of the door, the hook lost). Any other
	 * phase: nothing.
	 */
	public static int resume(int phase, boolean riding, boolean onGround, boolean cableThere, boolean nearCable) {
		if (phase != PHASE_HOOKED && phase != PHASE_ARMED || riding) {
			return RESUME_NONE;
		}
		if (onGround) {
			return phase == PHASE_HOOKED && cableThere ? RESUME_HOOK : RESUME_NONE;
		}
		if (phase == PHASE_ARMED) {
			return RESUME_ARM;
		}
		return cableThere && nearCable ? RESUME_HOOK : RESUME_OPEN;
	}
}
