package com.yourname.radaraddon.bread.entity;

/**
 * BREAD-HMG (user 11-20): what a heavy machine-gun round does and does not. Pure Java (offline test). Top-level class.
 * <p>A bullet is no missile: the mod finds its missiles, bombs and rockets by words in an entity's class name and
 * registry id ("tanshe", "missile", "rocket", ...), and everything found that way gets the launch guard, the own-hull
 * pass, radar warning, point-defence interception and the airburst gate. The round's first name,
 * {@code GunTurrettansheEntity} / {@code gun_turrettanshe}, was found - it could not hit a ship. So its names are kept
 * free of those words ({@link #namedLikeMunition}), and it has rules of its own here.
 */
public final class BreadHmgBulletRules {
	private BreadHmgBulletRules() {}

	/** Ticks a round flies at most (it has no gravity; 8 blocks a tick: 1200 blocks). */
	public static final int LIFE_TICKS = 150;
	/** Blocks no harder than planks are chipped (the weapon-station machine gun's rule, RcwsGuns.chipSoft). */
	public static final float SOFT_HARDNESS = 2.0F;

	/** Words the mod's munition classifiers look for (BreadMissileVsSafety.isMunition, MissileGuidanceSystem, RwrScan, MunitionAirburst, ChaseableMunitions, ...). */
	private static final String[] MUNITION_WORDS = {"missile", "rocket", "tanshe", "agm", "cruise", "jdam", "bomb", "torpedo", "nuke", "nuclear",
			"guided", "antitank", "antiair", "arm", "penetrat", "shell", "warhead"};

	/** True when {@code name} (a class name or a registry id, any case) would be taken for a munition by one of the classifiers. */
	public static boolean namedLikeMunition(String name) {
		if (name == null) {
			return false;
		}
		String n = name.toLowerCase(java.util.Locale.ROOT);
		for (String w : MUNITION_WORDS) {
			if (n.contains(w)) {
				return true;
			}
		}
		return false;
	}

	/** The round passes through this block without harm: it belongs to the ship (id, 0 = none) the gun that fired it stands on. */
	public static boolean passesOwnHull(long launchShip, long hitShip) {
		return launchShip != 0L && launchShip == hitShip;
	}

	/** The block is chipped: breakable, and no harder than planks. */
	public static boolean chips(float hardness) {
		return hardness >= 0.0F && hardness <= SOFT_HARDNESS;
	}

	public static boolean expired(int age) {
		return age > LIFE_TICKS;
	}
}
