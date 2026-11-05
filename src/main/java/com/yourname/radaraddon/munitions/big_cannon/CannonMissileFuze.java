package com.yourname.radaraddon.munitions.big_cannon;

/**
 * Built-in contact fuze of the gun-launched missile (user 11-02: "炮射导弹没有伤害").
 * <p>
 * The round is a CBC {@code FuzedBigCannonProjectile}: CBC only detonates it on impact through a fuze ITEM
 * ({@code canDetonate} needs {@code fuze.getItem() instanceof FuzeItem}, CBC 5.8.2). Its own proximity fuse needs a radar
 * lock, and the guidance system's hull fuse waits the generic 25-tick arming (~150 blocks at gun speed). So a round
 * loaded without a fuze, or fired without a lock, or hitting a hull inside ~150 blocks, hit the target as an inert slug.
 * <p>
 * The missile now detonates on its first armed contact when no fuze item fired. Own-ship blasts stay cancelled by the
 * ExplosionEvent.Start own-ship guard (WeaponDestruction.allowStart), as for every other warhead.
 */
final class CannonMissileFuze {
	/** missile_tick counts from 1 on the first server tick; tick 1 is the muzzle exit. */
	static final int CONTACT_ARM_TICKS = 2;

	private CannonMissileFuze() {}

	static boolean contactArmed(int missileTick) {
		return missileTick >= CONTACT_ARM_TICKS;
	}
}
