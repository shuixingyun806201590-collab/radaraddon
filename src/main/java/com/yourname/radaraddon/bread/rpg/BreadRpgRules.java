package com.yourname.radaraddon.bread.rpg;

/** Handheld RPG numbers in one place (pure). Container calibration changes only these. */
public final class BreadRpgRules {
	/** Muzzle speed, blocks per tick (bread 6.0). Card 3.2: lower toward 3.0 only if tests show pass-through. */
	public static final float SPEED = 6.0F;
	/** Random spread handed to AbstractArrow.shoot is drawn from [0, MAX_SPREAD) per shot (bread 0..0.25). */
	public static final float MAX_SPREAD = 0.25F;
	public static final int COOLDOWN_TICKS = 40;
	/** Self-destruct age; the rocket air-bursts through the same terminal (bread: 5 s). */
	public static final int LIFE_TICKS = 100;
	/** Clear space needed in front of the eye before a shot leaves the tube. */
	public static final double MUZZLE_CLEAR = 2.0;
	public static final double RECOIL = 0.2;

	/** HEAT: living radius and damage (blocks: BreadRpgBlockBreak, at most 4 cells / 24 resistance). */
	public static final double HEAT_RADIUS = 3.5;
	public static final float HEAT_DAMAGE = 20.0F;
	public static final double HE_RADIUS = 5.5;
	public static final float HE_DAMAGE = 35.0F;

	private BreadRpgRules() {}
}
