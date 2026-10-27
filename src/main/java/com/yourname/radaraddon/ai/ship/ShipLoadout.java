package com.yourname.radaraddon.ai.ship;

/**
 * One blueprint's virtual weapons and handling for the ship AI (SH-1, user 10-27 "全部虚空弹"). Ranges in metres, gaps in seconds.
 * The gun band is where the ship wants to fight: inside it the AI turns broadside, beyond it closes, under it opens. Rounds per sortie
 * (ASM / SAM) are not refilled until the hull goes home. Top-level data class; {@link #of} maps a blueprint name (more come with the user's
 * blueprints, user 10-27 "后续会给蓝图").
 */
public final class ShipLoadout {
	/** Main gun: CBC HE, muzzle speed (blocks/tick), range of the solution, shots a salvo and seconds between salvos, turrets (fore, aft). */
	public double gunSpeed = 12, gunRange = 1700, gunGap = 4;
	public int gunSalvo = 2;
	/** Turret arcs (degrees off the bow both ways a turret can bear): fore bears ahead, aft bears astern (blind within AFT_BLIND of the bow). */
	public double foreArc = 150, aftBlind = 30;
	/** The band the ship fights in (m), around its gun range. */
	public double bandMin = 900, bandMax = 1500;
	/** Anti-ship missiles: rounds a sortie, a salvo, seconds between salvos, window (m). */
	public int asmRounds = 4, asmSalvo = 2;
	public double asmGap = 40, asmMin = 1200, asmMax = 7000;
	/** Surface-to-air missiles at player aircraft: rounds a sortie, seconds between rounds, reach (m). */
	public int samRounds = 8;
	public double samGap = 3, samMax = 4500;
	/** Handling: top speed and cruise (m/s), the largest pivot command (rad/s; SH-NAV plans its bends with it: 0.3 = 83 m radius). */
	public double maxSpeed = 12, cruise = 9, maxPivot = 0.3;
	/** Draft (m): the least water depth the navigation sails over (xgetl 8; CampaignTerrain.SHIP_DEPTH 12 is what a spawn point needs). */
	public double draft = 8;
	/**
	 * Helm smoothing (TAOV HelmControlProperty cruise rates / limits): how fast thrust and pivot commands come in. xgetl's saved helm:
	 * cruise_max_acc 1.5, cruise_max_omega 1.2 (the ship AI core uses the same numbers).
	 */
	public double accRate = 0.22, maxAcc = 1.5, angRate = 5, maxAngAcc = 1.2;
	/** Fleet round (FleetRound name) of the anti-ship and surface-to-air missiles. */
	public String asmRound = "KH35U", samRound = "ESSM";

	public static ShipLoadout of(String blueprint) {
		return new ShipLoadout(); // xgetl, and the default until the user's blueprints bring their own rows
	}
}
