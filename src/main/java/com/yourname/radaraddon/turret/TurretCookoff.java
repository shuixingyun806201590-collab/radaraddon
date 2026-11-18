package com.yourname.radaraddon.turret;

/**
 * PL-023 §10 (user 11-18: "有弹药的话直接弹药殉爆"; "1 封顶"): how hard a turret's ammunition goes off. Units: one big-cannon
 * projectile or one propellant charge / cartridge = 1, one autocannon round or cartridge = {@link #AUTO_UNIT}. No
 * ammunition, no blast. The power is the destruction service's HE power (CBC's own HE shell is 8); capped at
 * {@link #CAP} = three such shells (user 11-18: 24 confirmed). An ammunition store shot through (user 11-18, option
 * "乙"): a big-cannon round always sets it off; an autocannon breaking the box does so with {@link #storeChance}, and
 * when it does not the ammunition spills like any other content. Pure Java. Top-level class.
 */
public final class TurretCookoff {
	/** Power of the blast with the first unit, and what every further unit adds. */
	public static final double BASE = 3.0, PER_UNIT = 0.5;
	/** The cap: three CBC HE shells (8 each). */
	public static final double CAP = 24.0;
	public static final double AUTO_UNIT = 0.1;
	/** Autocannon breaking an ammunition store: chance of a cook-off = 20 % + 5 % per unit in that store, at most 80 %. */
	public static final double STORE_BASE = 0.20, STORE_PER_UNIT = 0.05, STORE_MAX = 0.80;
	/** Ticks of holding a wrench on the ring to put a blown-off turret back (about 8 s; a click repeats every 4 ticks). */
	public static final int REATTACH_CLICKS = 40;
	/** Game ticks after which an abandoned reattachment starts over (as a track repair keeps its progress for 30 s). */
	public static final int REATTACH_KEEP = 600;

	private TurretCookoff() {}

	/** Blast power for {@code units} of ammunition; 0 when there is none (the turret only jams). */
	public static double power(double units) {
		if (!(units > 0.0)) {
			return 0.0;
		}
		return Math.min(CAP, BASE + PER_UNIT * Math.max(0.0, units - 1.0));
	}

	/** Chance that a store holding {@code units} of ammunition goes off when {@code bigRound} (or an autocannon) breaks it. */
	public static double storeChance(boolean bigRound, double units) {
		if (!(units > 0.0)) {
			return 0.0;
		}
		return bigRound ? 1.0 : Math.min(STORE_MAX, STORE_BASE + STORE_PER_UNIT * units);
	}

	/** Whether the store goes off, {@code roll} uniform in [0, 1). */
	public static boolean storeCooksOff(boolean bigRound, double units, double roll) {
		return roll < storeChance(bigRound, units);
	}

	/**
	 * Review M7: a ring's removal counts as "destroyed by fire" only in the very tick a cannon round, an explosion or
	 * the destruction service marked it ({@code hitTick}; {@link Long#MIN_VALUE}: never).
	 */
	public static boolean byFire(long hitTick, long now) {
		return hitTick != Long.MIN_VALUE && hitTick == now;
	}

	/** Reattachment progress after one more click at {@code now}; a pause over {@link #REATTACH_KEEP} starts over. */
	public static int reattachStep(int progress, long lastClick, long now) {
		if (progress > 0 && (now < lastClick || now - lastClick > REATTACH_KEEP)) {
			progress = 0;
		}
		return Math.min(REATTACH_CLICKS, progress + 1);
	}
}
