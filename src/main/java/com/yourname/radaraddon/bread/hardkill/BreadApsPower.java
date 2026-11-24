package com.yourname.radaraddon.bread.hardkill;

/**
 * B2A-2 r4 (3.3) APS power, pure: 40,000 FE store, 1,000 FE/tick in, 400 FE every 20 ticks while on, 2,000 FE a shot;
 * switching on needs one shot plus one second of standby. Only the three vehicle launchers use it (the portable one is
 * self-powered).
 */
public final class BreadApsPower {
	public static final int CAPACITY = 40_000;
	public static final int MAX_IN = 1_000;
	public static final int STANDBY_PERIOD = 20;
	public static final int STANDBY_COST = 400;
	public static final int SHOT_COST = 2_000;
	public static final int START_MIN = SHOT_COST + STANDBY_COST;

	/** 3.3a: one draw from ship batteries: at most this much, from at most this many batteries. */
	public static final int DRAW_MAX = 4_000;
	public static final int DRAW_BATTERIES = 8;
	/** A block entity counts as a battery when it lets energy out and holds at least this much. */
	public static final int BATTERY_MIN = 10_000;
	/** Per ship: rescan for batteries at most this often (and only when one of its APS is short). */
	public static final int SCAN_PERIOD = 100;

	private BreadApsPower() {}

	/**
	 * How much to take from each battery, in order: never more than a battery offers, at most {@code batteries} of
	 * them, and in total at most min(need, cap).
	 */
	public static int[] plan(int need, int[] available, int cap, int batteries) {
		int[] take = new int[available.length];
		int left = Math.max(0, Math.min(need, cap));
		for (int i = 0; i < available.length && i < batteries && left > 0; i++) {
			int t = Math.max(0, Math.min(available[i], left));
			take[i] = t;
			left -= t;
		}
		return take;
	}

	public static boolean canStart(int stored) {
		return stored >= START_MIN;
	}

	public static boolean canFire(int stored) {
		return stored >= SHOT_COST;
	}

	/** Energy left after one standby charge, or -1 when it cannot be paid (switch off). */
	public static int afterStandby(int stored) {
		return stored >= STANDBY_COST ? stored - STANDBY_COST : -1;
	}

	/** Standby is charged on these game ticks (spread by position so a fleet of APS does not all charge on one tick). */
	public static boolean standbyTick(long gameTime, long posHash) {
		return Math.floorMod(gameTime + posHash, STANDBY_PERIOD) == 0;
	}
}
