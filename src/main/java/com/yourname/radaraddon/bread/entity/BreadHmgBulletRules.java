package com.yourname.radaraddon.bread.entity;

/**
 * BREAD-HMG-2 card 3.1: the heavy machine-gun round's pure rules (no Minecraft, offline-tested by
 * {@code tools/ai/bread/test_bread_hmg_bullet.sh}).
 */
public final class BreadHmgBulletRules {
	static final int LIFE_TICKS = 150;
	static final float SOFT_HARDNESS = 2.0F;
	/** Muzzle guard, the same as {@code RcwsGuns.chipSoft}: blocks within 1.5 of the muzzle (squared 2.25) in the first 2 ticks. */
	static final double MUZZLE_GUARD_SQR = 2.25;
	static final int MUZZLE_GUARD_TICKS = 2;
	/** Near-miss check: every 4 ticks, players within 6 blocks, at most once per round. */
	static final int FLYBY_EVERY = 4;
	static final double FLYBY_RANGE = 6.0;

	/** Words that shared classes (BreadMissileVsSafety, MunitionAirburst, RwrScan ...) use to call an entity a munition. */
	private static final String[] MUNITION_WORDS = { "missile", "rocket", "tanshe", "agm", "cruise", "jdam", "bomb", "torpedo", "nuke",
			"nuclear", "guided", "antitank", "antiair", "arm", "penetrat", "shell", "warhead" };

	private BreadHmgBulletRules() {}

	public static boolean namedLikeMunition(String lower) {
		if (lower == null) return false;
		for (String w : MUNITION_WORDS) {
			if (lower.contains(w)) return true;
		}
		return false;
	}

	public static boolean passesOwnHull(long launchShip, long hitShip) {
		return launchShip != 0L && launchShip == hitShip;
	}

	public static boolean chips(float hardness) {
		return hardness >= 0.0F && hardness <= SOFT_HARDNESS;
	}

	public static boolean expired(int age) {
		return age > LIFE_TICKS;
	}

	/** The first ticks out of the barrel do not resolve hits on blocks right at the muzzle (the gun's own turret). */
	public static boolean muzzleGuarded(int age, double distSqrFromMuzzle) {
		return age <= MUZZLE_GUARD_TICKS && distSqrFromMuzzle < MUZZLE_GUARD_SQR;
	}

	public static boolean flybyTick(int age) {
		return age > 0 && age % FLYBY_EVERY == 0;
	}
}
