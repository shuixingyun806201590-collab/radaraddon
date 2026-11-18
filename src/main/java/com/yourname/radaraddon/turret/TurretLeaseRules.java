package com.yourname.radaraddon.turret;

/**
 * CREW-P3T part A: who may write to one turret - its ring's yaw and its trunnions' elevation and trigger share one
 * {@link TurretLease} (a turret has one writer; a trunnion that stands alone has a lease of its own). Outside callers
 * (the crew back end, the ground AI, {@code /radar_turret} as a hand) go through {@link #write}; what the turret does to
 * itself (laying the guns level while it stows, a cook-off, a wreck) writes without a lease and is nobody's claim.
 * Pure Java. Top-level class.
 */
public final class TurretLeaseRules {
	private TurretLeaseRules() {}

	/**
	 * {@code who} wants to lay or fire at {@code now}. Refused while the turret is not active or is stowing (the lease is
	 * left as it is: a stow is not a hand taking over), and while a higher writer holds the lease; else the lease is
	 * {@code who}'s from now.
	 */
	public static boolean write(TurretLease lease, int who, long now, boolean active, boolean stowing) {
		if (!active || stowing) {
			return false;
		}
		return lease.claim(who, now);
	}

	/**
	 * {@code who} keeps the lease without ordering anything (card review H1: a gunner who is on target sends no command
	 * for longer than the lease lasts). Same answer as {@link #write}.
	 */
	public static boolean hold(TurretLease lease, int who, long now, boolean active, boolean stowing) {
		return write(lease, who, now, active, stowing);
	}

	/** {@code who} may stop or let go: whenever nobody higher holds the lease - also while the turret stows. */
	public static boolean mayStop(TurretLease lease, int who, long now) {
		return lease.holder(now) <= who;
	}

	/** An autocannon's trigger held by {@code triggerWho} must be let go: the turret stows / is off, or the lease is no longer theirs. */
	public static boolean triggerLost(TurretLease lease, int triggerWho, long now, boolean active, boolean stowing) {
		return !active || stowing || lease.holder(now) != triggerWho;
	}

	/** Ticks after the trigger was last held in which a drop of the magazine still counts as rounds fired (the round in the breech leaves a tick late). */
	public static final int COUNT_GRACE = 2;

	/**
	 * Rounds an autocannon fired between two ticks (review AM2): the drop of its ammunition, counted only while the
	 * trigger is or just was held ({@code now <= countUntil}) - a magazine taken off by hand is not a shot.
	 */
	public static int autoShots(int lastAmmo, int ammo, long now, long countUntil) {
		return lastAmmo >= 0 && ammo >= 0 && ammo < lastAmmo && now <= countUntil ? lastAmmo - ammo : 0;
	}

	/** Rounds a big cannon fired in one firing call (review AM1): one, however many projectiles the round turns into (grapeshot, shrapnel). */
	public static int bigShots(int newProjectiles) {
		return newProjectiles > 0 ? 1 : 0;
	}
}
