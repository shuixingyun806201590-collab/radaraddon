package com.yourname.radaraddon.turret;

/**
 * PL-023 P1: what a CBC round does to one block, by CBC's own arithmetic (CBC 5.8.2
 * {@code AbstractBigCannonProjectile.calculateBlockPenetration} / {@code AbstractAutocannonProjectile.calculateBlockPenetration}),
 * so a block on an active turret takes a hit exactly as the same block on the hull. CBC's methods cannot be called for a
 * turret block: they write the world at the hit position. Pure Java (the game side reads CBC's numbers and applies the
 * result). Top-level class.
 */
public final class TurretPen {
	public static final int BOUNCE = 0, PENETRATE = 1, STOP = 2;
	/** CBC PartialBlockDamageManager: a block is destroyed when its accumulated damage reaches this many toughnesses. */
	public static final int PARTIAL_PARTS = 10;

	private TurretPen() {}

	/**
	 * A big cannon round. {@code incidence} = max(0, −v̂·n); {@code roll} uniform in [0, 1) (drawn by the caller, as CBC
	 * draws it from the level's random); {@code unbreakable} = griefing off or an indestructible block.
	 */
	public static TurretPenResult big(double mass, double velMag, double incidence, double minVelForBonus, double bonusScale, double toughness,
			double hardness, double penetration, double roundToughness, double deflection, double baseBounce, boolean surfaceImpact,
			boolean canBounce, boolean unbreakable, double roll) {
		double bonus = 1.0 + Math.max(0.0, (velMag - minVelForBonus) * bonusScale);
		double incidentVel = velMag * incidence;
		double momentum = mass * incidentVel * bonus;
		double toughnessPenalty = toughness - momentum;
		double hardnessPenalty = hardness - penetration;
		double bounceBonus = Math.max(1.0 - hardnessPenalty, 0.0);
		double bounceChance = deflection < 0.01 || incidence > deflection ? 0.0 : Math.max(baseBounce, 1.0 - incidence / deflection) * bounceBonus;
		boolean broken = toughnessPenalty < 0.01 && !unbreakable;
		int outcome = surfaceImpact && canBounce && roll < bounceChance ? BOUNCE : broken ? PENETRATE : STOP;
		boolean shatter = surfaceImpact && outcome != BOUNCE && hardnessPenalty > roundToughness;
		float durabilityPenalty = ((float) Math.max(0.0, hardnessPenalty) + 1.0F) * (float) toughness / (float) incidentVel;
		double left;
		if (broken) {
			left = incidentVel < 1.0e-4 ? 0.0 : Math.max((float) mass - durabilityPenalty, 0.0F);
		} else if (outcome == STOP) {
			left = 0.0;
		} else {
			left = incidentVel < 1.0e-4 ? 0.0 : Math.max((float) mass - durabilityPenalty / 2.0F, 0.0F);
		}
		return new TurretPenResult(outcome, broken, left, shatter, 0);
	}

	/** An autocannon round: never passes through; it bounces or stops, and adds partial damage to the block. */
	public static TurretPenResult auto(double mass, double velMag, double incidence, double minVelForBonus, double bonusScale, double hardness,
			double penetration, double roundToughness, double deflection, double baseBounce, boolean surfaceImpact, boolean canBounce,
			boolean unbreakable, double roll) {
		double bonus = 1.0 + Math.max(0.0, (velMag - minVelForBonus) * bonusScale);
		double momentum = mass * velMag * incidence * bonus;
		double hardnessPenalty = Math.max(hardness - penetration, 0.0);
		double bounceChance = deflection < 0.01 || incidence > deflection ? 0.0 : Math.max(baseBounce, 1.0 - incidence / deflection);
		int outcome = surfaceImpact && canBounce && roll < bounceChance ? BOUNCE : STOP;
		boolean shatter = surfaceImpact && outcome != BOUNCE && hardnessPenalty > roundToughness;
		if (hardnessPenalty > 0.01) {
			momentum = roundToughness < 0.01 ? 0.0 : momentum * Math.max(0.25, 1.0 - hardnessPenalty / roundToughness);
		}
		int damage = unbreakable ? 0 : Math.max((int) Math.ceil(momentum), 0);
		return new TurretPenResult(outcome, false, mass, shatter, damage);
	}

	/** CBC's partial damage rule: true when {@code total} accumulated damage destroys a block of this toughness. */
	public static boolean partialDestroys(int total, double toughness) {
		if (!(toughness > 0.0)) {
			return total > 0;   // CBC multiplies by 1 / toughness: a block of toughness 0 goes at any damage
		}
		return (int) Math.floor(total / toughness) >= PARTIAL_PARTS;
	}
}
