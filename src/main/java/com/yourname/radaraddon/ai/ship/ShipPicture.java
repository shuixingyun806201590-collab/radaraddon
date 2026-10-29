package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.tac.TacV;

/**
 * What the ship AI knows on one tick (SI units, world frame; heading = atan2(forward.x, forward.z)). Filled by ShipPilot from the world, by
 * the tests from ShipHelmModel. Top-level data class, public fields.
 */
public final class ShipPicture {
	/** Game time (s). */
	public double t;
	public TacV pos = TacV.ZERO;
	public double heading, speed, yawRate;
	/** Hull hit points left (0..1), hull radius (m). */
	public double hp = 1, radius = 20;
	/** Where it retreats / patrols round (the stronghold it fights for, or its spawn); the campaign has recalled it. */
	public TacV home = TacV.ZERO;
	public boolean recall;
	/** Surface target (a player's VS ship, or a player on the shore): the one it manoeuvres on and shoots the gun / ASM at. */
	public boolean hasTarget;
	public TacV tpos = TacV.ZERO, tvel = TacV.ZERO;
	/** The surface target is a VS hull (anti-ship missiles need one). */
	public boolean targetShip;
	/** Nearest player aircraft in reach (surface-to-air missiles only). */
	public boolean hasAir;
	public TacV apos = TacV.ZERO;
	/** Rounds left this sortie. */
	public int asm, sam;
	/** Fleet: a wingman holds this slot point (ShipNavFormation) when it is not fighting; the lead's target is its target. */
	public boolean wing;
	public TacV slot = TacV.ZERO;
	/** Fleet: wingmen following this hull (a lead patrols a wider circle so the wedge is not wrung round tight turns). */
	public int followers;
	/**
	 * SH-3 (a player-placed core): the owner's order; the patrol radius (m, 0 = the campaign's defaults); the GOTO point; whether the
	 * rules of engagement let the guns fire now (ShipIffRule.mayFire: FREE, or RETURN_FIRE once fired upon); whether the hull is at
	 * its GOTO point / holding. The campaign's warships: PATROL, radius 0, mayFire true.
	 */
	public ShipOrder order = ShipOrder.PATROL;
	public double patrolRadius;
	public TacV goal = TacV.ZERO;
	public boolean mayFire = true;
}
