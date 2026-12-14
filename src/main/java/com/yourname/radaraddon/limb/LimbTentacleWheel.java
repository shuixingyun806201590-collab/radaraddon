package com.yourname.radaraddon.limb;

/**
 * LIMB-10 (user 11-18 「长按鼠标右键 此时能唤出准信和菜单轮盘」): the tentacle wheel's rules - what the crosshair is on, which
 * orders the wheel offers for it (and for what the tentacles hold), when the server refuses an order. Pure: the client's
 * wheel (LimbTentacleOverlay - the radio wheel's system: RadioRoseModel picks the sector, RadioWheelChrome draws it), the
 * server's check of an order (LimbTentacleOps) and the offline test use exactly this. Top-level class.
 */
public final class LimbTentacleWheel {
	/** What the crosshair is on. */
	public static final int AIM_NONE = 0, AIM_GROUND = 1, AIM_CEILING = 2, AIM_WALL = 3, AIM_MOB = 4, AIM_SHIP = 5;
	/** What the ship's tentacles hold. */
	public static final int HOLD_NONE = 0, HOLD_MOB = 1, HOLD_SHIP = 2;
	/** Orders (packet ids: never renumber - limb_drive protocol). */
	public static final int RETRACT = 0, BRACE = 1, HANG = 2, GRAB = 3, PLACE = 4, SLAM = 5, FLING = 6, RELEASE = 7, LIFT_SHIP = 8, STING = 9, SWARM = 10, MOVE = 11, EXTRACT = 12;
	/** Each order's lang key suffix (message.radaraddon.limb_tentacle.act.*). */
	public static final String[] KEYS = {"retract", "brace", "hang", "grab", "place", "slam", "fling", "release", "lift_ship", "sting", "swarm", "move", "extract"};
	/** The furthest an order's target may be from the driver's eye (blocks). */
	public static final double RANGE = 64.0;

	// Direct manipulation is a held input, never a radial-menu option.
	public static final int GUIDE = 13;
	public static final int GUIDE_TIMEOUT = 8;
	public static int quick(int aim, int hold) {
		if (hold!=HOLD_NONE) return RELEASE;
		return aim==AIM_MOB ? GRAB : aim==AIM_SHIP ? LIFT_SHIP : RETRACT;
	}

	private LimbTentacleWheel() {}

	/** What a hit is: a block face (its normal's y: up 1, down -1, a side 0), on a ship or not; a living thing; nothing. */
	public static int aimOf(boolean block, int faceY, boolean onShip, boolean mob) {
		if (mob) {
			return AIM_MOB;
		}
		if (!block) {
			return AIM_NONE;
		}
		if (onShip) {
			return AIM_SHIP;
		}
		return faceY > 0 ? AIM_GROUND : faceY < 0 ? AIM_CEILING : AIM_WALL;
	}

	/**
	 * The orders offered (in the wheel's order, clockwise from the top). Holding a living thing: slam it down, fling it
	 * up, put it where the crosshair is (a block's top), let go. Holding a ship: slam it (again and again), put it down,
	 * let go. Free: on the ground brace the hull on it, on a ceiling or a wall hang from it, on a living thing grab it, on a
	 * ship lift it whole (the server weighs it), sting it, or set on it as a formation (user 11-18: one holds the ship, the
	 * rest sting it open and pull out who is inside); always: draw the tentacles back.
	 */
	public static int[] options(int aim, int hold) {
		boolean onBlock = aim == AIM_GROUND || aim == AIM_WALL || aim == AIM_CEILING;
		// LIMB-12: holding something, the hull still crawls (real client scene L: a spare arm held a villager and the MOVE
		// key did nothing - "key_none")
		if (hold == HOLD_MOB) {
			return aim == AIM_GROUND ? new int[] {SLAM, FLING, PLACE, RELEASE, MOVE} : onBlock ? new int[] {SLAM, FLING, RELEASE, MOVE}
					: new int[] {SLAM, FLING, RELEASE};
		}
		if (hold == HOLD_SHIP) {
			return aim == AIM_GROUND ? new int[] {SLAM, PLACE, RELEASE, MOVE} : onBlock ? new int[] {SLAM, RELEASE, MOVE} : new int[] {SLAM, RELEASE};
		}
		return switch (aim) {
			case AIM_GROUND -> new int[] {MOVE, BRACE, RETRACT, EXTRACT};   // LIMB-12: MOVE - a hull with only tentacles crawls there
			case AIM_CEILING, AIM_WALL -> onBlock ? new int[] {MOVE, HANG, RETRACT, EXTRACT} : new int[] {RETRACT};
			case AIM_MOB -> new int[] {GRAB, RETRACT};
			case AIM_SHIP -> new int[] {LIFT_SHIP, STING, SWARM, RETRACT, EXTRACT};
			default -> new int[] {RETRACT};
		};
	}

	/** Whether {@code order} is one the wheel offers for this aim and hold. */
	public static boolean offered(int order, int aim, int hold) {
		for (int o : options(aim, hold)) {
			if (o == order) {
				return true;
			}
		}
		return false;
	}

	/**
	 * LIMB-11 (user 11-18 「可以使用快捷键操控而不是轮盘了」): the control helmet's keys (Alt + 1 … 8 by default), each one kind
	 * of order: grab (a living thing; a ship: lift it), strike (holding: slam; a ship: sting it), fling, put here, let go,
	 * hold on (the ground: brace; a ceiling / wall: hang), swarm, draw back. Their lang suffixes (key.radaraddon.limb_*).
	 */
	public static final int K_GRAB = 0, K_STRIKE = 1, K_FLING = 2, K_PLACE = 3, K_RELEASE = 4, K_ANCHOR = 5, K_SWARM = 6, K_RETRACT = 7, K_MOVE = 8, KEY_COUNT = 9;
	public static final String[] KEY_NAMES = {"grab", "strike", "fling", "place", "release", "anchor", "swarm", "retract", "move"};

	/** The order key {@code key} gives for this aim and hold: one the wheel would offer (-1: none - the key does nothing there). */
	public static int keyOrder(int key, int aim, int hold) {
		int o = switch (key) {
			case K_GRAB -> aim == AIM_SHIP ? LIFT_SHIP : GRAB;
			case K_STRIKE -> hold != HOLD_NONE ? SLAM : STING;
			case K_FLING -> FLING;
			case K_PLACE -> PLACE;
			case K_RELEASE -> RELEASE;
			case K_ANCHOR -> aim == AIM_GROUND ? BRACE : HANG;
			case K_SWARM -> SWARM;
			case K_RETRACT -> RETRACT;
			case K_MOVE -> MOVE;
			default -> -1;
		};
		return o >= 0 && offered(o, aim, hold) ? o : -1;
	}

	/**
	 * Why the server refuses an order (a lang key suffix, message.radaraddon.limb_tentacle.say.*), or null: the sender not on
	 * a seat ({@code seated}), the target {@code distance} from their eye past {@link #RANGE} (or not a number); for a grab
	 * also a boss, a player while PvP is off ({@code pvp}: the server allows it and the driver may harm them), a player who
	 * cannot be hurt ({@code untouchable}: creative / spectator).
	 */
	public static String refusal(boolean seated, double distance, boolean grab, boolean boss, boolean player, boolean pvp, boolean untouchable) {
		if (!seated) {
			return "not_seated";
		}
		if (!(distance <= RANGE)) {
			return "too_far";
		}
		if (!grab) {
			return null;
		}
		if (boss) {
			return "cannot_grab";
		}
		if (player && !pvp) {
			return "pvp_off";
		}
		return player && untouchable ? "cannot_grab" : null;
	}
}
