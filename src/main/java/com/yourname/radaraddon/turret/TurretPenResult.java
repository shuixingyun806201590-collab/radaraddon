package com.yourname.radaraddon.turret;

/**
 * PL-023 P1: {@link TurretPen}'s verdict on one block: the round's kinematics ({@link TurretPen#BOUNCE} /
 * {@link TurretPen#PENETRATE} / {@link TurretPen#STOP}), whether the block is gone, the round's mass afterwards, whether
 * the round shatters, and for an autocannon round the damage to add to the block's partial damage (0 for big cannon
 * rounds). Pure Java. Top-level class.
 */
public final class TurretPenResult {
	public final int outcome;
	public final boolean blockBroken;
	public final double mass;
	public final boolean shatter;
	public final int partialDamage;

	TurretPenResult(int outcome, boolean blockBroken, double mass, boolean shatter, int partialDamage) {
		this.outcome = outcome;
		this.blockBroken = blockBroken;
		this.mass = mass;
		this.shatter = shatter;
		this.partialDamage = partialDamage;
	}
}
