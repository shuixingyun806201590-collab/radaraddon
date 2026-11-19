package com.yourname.radaraddon.parachute;

/**
 * PC-6 (user 11-14: the 101st's T-5 and its static line): the rules of hooking up, as numbers. A jumper hooks his static
 * line's snap onto the anchor cable over the aircraft's door; the snap slides along the cable; once he is out of the door
 * and the line runs taut it opens his pack. Pure (offline tests through javac). Top-level class.
 */
public final class StaticLineMath {
	private StaticLineMath() {}

	/**
	 * PC-6 r3 (user 11-15 "我希望自动开伞能等人出飞机后 下降50多格再开伞或者玩家也能自己手动开伞"): out of the door the line
	 * only arms the pack; it opens itself once he has fallen this far below where he left (blocks) - before that he may
	 * pull it himself (an empty hand, a block, the key) - or sooner if the ground comes within {@link #safeHeight}.
	 */
	public static final double FREEFALL = 50.0;
	/** Ticks between the free fall's countdown on the action bar. */
	public static final int COUNT_STEP = 10;

	/**
	 * The height a round canopy pulled at {@code speed} (blocks a tick, falling) needs to slow to a safe touchdown, with a
	 * margin: ParachuteMath's opening takes about 8 + 9 x speed blocks to come under HARD_LANDING; this asks 12 + 10 x speed.
	 */
	public static double safeHeight(double speed) {
		return 12.0 + 10.0 * Math.max(0.0, speed);
	}

	/**
	 * Armed and falling: open now - {@link #FREEFALL} fallen since the door, or the ground ({@code groundBelow}, blocks;
	 * +inf for none in reach) within {@link #safeHeight} at this {@code speed}; and free to open. Not a number: no.
	 */
	public static boolean opensFree(double drop, double groundBelow, double speed, boolean canDeploy) {
		return canDeploy && (drop >= FREEFALL || groundBelow <= safeHeight(speed));
	}

	/** The static line's length, snap to pack (blocks; the T-4's 15 ft). */
	public static final double LINE = 4.5;
	/** This far from the cable the snap comes off whatever else (creative flight, an elytra, a teleport). */
	public static final double FAR = 32.0;
	/** Out of the door: off the deck this many ticks running, and this far below the last deck he stood on. */
	public static final int AIRBORNE = 4;
	public static final double BELOW_DECK = 0.5;
	/** Ticks between looks for the jump lights round a cable (their states are read every tick). */
	public static final int LIGHT_RESCAN = 100;
	/** How long a used static line and its pack cover trail from the door (ticks). */
	public static final int TRAIL_TICKS = 600;
	/**
	 * User 11-18 ("那个线缆都被他们拉扯到飞机外了"): a used line is reeled back to the cable once its jumper is under his canopy
	 * - over REEL_TICKS, its end (and the cover) sliding back along it - or REEL_AFTER after the jump if he never is.
	 */
	public static final int REEL_TICKS = 40, REEL_AFTER = 200;

	/** When a used line pulled at {@code start} starts reeling in: {@code underCanopy} now, else REEL_AFTER after the jump. */
	public static boolean reelNow(long start, long now, boolean underCanopy) {
		return underCanopy || now - start >= REEL_AFTER;
	}

	/** How much of a used line is left (1 all of it, 0 none) at {@code time}, reeling since {@code reelFrom} (or never: 1). */
	public static double lineLeft(double time, long reelFrom) {
		if (reelFrom == Long.MIN_VALUE) {
			return 1.0;
		}
		double q = Math.min(1.0, Math.max(0.0, (time - reelFrom) / REEL_TICKS));
		return 1.0 - q * q * (3.0 - 2.0 * q);
	}
	/** Ticks between the jumpmaster's commands once hooked up. */
	public static final int CMD_STEP = 40;
	/** The jumpmaster's commands: check equipment, sound off, stand in the door; then the light's red (ready) or green (go). */
	public static final int CHECK = 0, SOUND_OFF = 1, STAND_DOOR = 2, RED = 3, GO = 4, NONE = -1;
	/** What a jump light near the cable shows: none, red, green. */
	public static final int LIGHT_NONE = 0, LIGHT_RED = 1, LIGHT_GREEN = 2;

	/** PC-7: the lights round a cable, one more read: any green - green; else any light - red; none - none. */
	public static int lightWith(int sofar, boolean green) {
		return green || sofar == LIGHT_GREEN ? LIGHT_GREEN : LIGHT_RED;
	}

	/** Where the snap rides on the cable: the jumper's coordinate along it, kept between its ends {@code lo}..{@code hi}. */
	public static double snap(double lo, double hi, double x) {
		if (!Double.isFinite(x)) {
			return lo;
		}
		return x < lo ? lo : x > hi ? hi : x;
	}

	/**
	 * Out of the door and the line taut: the static line opens the pack. Off the deck {@link #AIRBORNE} ticks running and
	 * {@link #BELOW_DECK} under it (a jump in the cabin, a step down, never), the line run out, the pack free to open
	 * ({@code canDeploy}: not riding, not in water...), and not standing on the cable's own ship.
	 */
	public static boolean opens(double dist, int airborneTicks, double belowDeck, boolean canDeploy, boolean onCableShip) {
		return !onCableShip && airborneTicks >= AIRBORNE && belowDeck > BELOW_DECK && dist > LINE && canDeploy;
	}

	/**
	 * The snap comes off: {@link #FAR} from the cable; or standing on other ground past the line's length. Never by the
	 * distance while standing on the cable's own ship (the server's copy of a player on a fast ship lags its transform).
	 */
	public static boolean unhooks(double dist, boolean onGround, boolean onCableShip) {
		return dist > FAR || onGround && !onCableShip && dist > LINE;
	}

	/**
	 * The command due {@code ticksHooked} after hooking up: {@link #CHECK}, {@link #SOUND_OFF}, {@link #STAND_DOOR} a
	 * {@link #CMD_STEP} apart; after them {@link #RED} or {@link #GO} by the nearest jump light, or {@link #NONE} without
	 * one. A green light means go at any time.
	 */
	public static int command(long ticksHooked, int light) {
		if (light == LIGHT_GREEN) {
			return GO;
		}
		long step = ticksHooked < 0 ? 0 : ticksHooked / CMD_STEP;
		if (step <= STAND_DOOR) {
			return (int) step;
		}
		return light == LIGHT_RED ? RED : NONE;
	}

	/** How far a slack line sags at its middle (blocks): {@code slack} = the line's length less the snap-to-pack distance. */
	public static double sag(double slack) {
		return 0.45 * Math.max(0.0, slack);
	}
}
