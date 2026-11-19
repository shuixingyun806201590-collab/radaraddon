package com.yourname.radaraddon.limb;

/**
 * LIMB-11 (user 11-18 「把机械腿和机械触手做一个控制站 …… 需要放置在本体vs结构上才能生效 …… 给予一个帽子或者说头盔 这个头盔是
 * 独一无二的」): whether a worn control helmet commands its station's ship now, and why not. Pure: the server's check of every
 * helmet order (LimbStation#link), the state it sends to the HUD and the offline test use exactly this. Top-level class.
 */
public final class LimbStationRules {
	/** The link: commands the ship; no helmet on the head; a helmet never given out by a station; its station gone (broken,
	 *  unloaded, another dimension); a newer helmet given out by that station (only the newest works); the station not on a
	 *  ship; the wearer too far from it. */
	public static final int OK = 0, NO_HELMET = 1, UNBOUND = 2, GONE = 3, STALE = 4, OFF_SHIP = 5, FAR = 6;
	/** Each status's lang key suffix (message.radaraddon.limb_station.status.*). */
	public static final String[] KEYS = {"ok", "no_helmet", "unbound", "gone", "stale", "off_ship", "far"};
	/** The furthest a helmet's wearer may be from its station (blocks, world). */
	public static final double RANGE = 64.0;
	/** A station gives a helmet to a player this near it (blocks: at the station's screen). */
	public static final double ISSUE_RANGE = 8.0;
	/** The state goes to a wearer every this many server ticks; the HUD holds it this many ms after the last. */
	public static final int SEND_TICKS = 5;
	public static final long FRESH_MS = 1500L;

	/**
	 * The station's settings (user 11-18 「挥摆力度 攻击力度 抓取目标筛选 类似于近防炮的拦截」): swing (strikes' joint speed and
	 * a fling's throw, percent), attack (slam damage, sting / slam block damage, percent), the stand-by pose, the automatic
	 * grab's targets (bits).
	 */
	public static final int SWING_MIN = 50, SWING_MAX = 200, ATTACK_MIN = 25, ATTACK_MAX = 200, PCT_STEP = 25;
	public static final int STANDBY_SCORPION = 0, STANDBY_COIL = 1, STANDBY_READY = 2, STANDBY_STYLES = 3;
	public static final int AUTO_MOBS = 1, AUTO_PLAYERS = 2, AUTO_CRAFT = 4, AUTO_ALL = 7;
	/** A ship counts as an aircraft to intercept at this speed or more (blocks/s); the automatic grab looks every this many ticks. */
	public static final double CRAFT_SPEED = 4.0;
	public static final int INTERCEPT_TICKS = 10;

	private LimbStationRules() {}

	public static int clampSwing(int pct) {
		return Math.max(SWING_MIN, Math.min(SWING_MAX, pct));
	}

	public static int clampAttack(int pct) {
		return Math.max(ATTACK_MIN, Math.min(ATTACK_MAX, pct));
	}

	public static int clampStandby(int style) {
		return style >= 0 && style < STANDBY_STYLES ? style : STANDBY_SCORPION;
	}

	public static int clampAuto(int bits) {
		return bits & AUTO_ALL;
	}

	/**
	 * Whether the automatic grab takes a living thing: not riding on the station's own ship (its crew), not a boss; a mob
	 * when it is hostile and mobs are on; a player when players are on, the server allows PvP, the station's holder may hurt
	 * them (not on their team) and they can be hurt (not creative / spectator).
	 */
	public static boolean livingTarget(int auto, boolean player, boolean hostile, boolean boss, boolean ownCrew, boolean pvp, boolean mayHarm, boolean untouchable) {
		if (ownCrew || boss) {
			return false;
		}
		if (player) {
			return (auto & AUTO_PLAYERS) != 0 && pvp && mayHarm && !untouchable;
		}
		return (auto & AUTO_MOBS) != 0 && hostile;
	}

	/** Whether the automatic grab takes another ship: aircraft on, not a friend (the IFF code), moving at CRAFT_SPEED or more. */
	public static boolean craftTarget(int auto, boolean friend, double speed) {
		return (auto & AUTO_CRAFT) != 0 && !friend && speed >= CRAFT_SPEED;
	}

	/** The link's status, checked in this order (the first failing one is the reason). */
	public static int status(boolean helmet, boolean bound, boolean found, boolean tokenOk, boolean onShip, double distance) {
		if (!helmet) {
			return NO_HELMET;
		}
		if (!bound) {
			return UNBOUND;
		}
		if (!found) {
			return GONE;
		}
		if (!tokenOk) {
			return STALE;
		}
		if (!onShip) {
			return OFF_SHIP;
		}
		return distance <= RANGE ? OK : FAR;
	}
}
