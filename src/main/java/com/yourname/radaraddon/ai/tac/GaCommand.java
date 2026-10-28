package com.yourname.radaraddon.ai.tac;

/**
 * One tick's decision of the ground-attack AI: where to point (world unit vector), at what speed (m/s), which virtual weapons and why.
 * fireAgm starts a two-round salvo (GaPilot spaces the rounds and picks the locks). Top-level data class.
 */
public final class GaCommand {
	public GaMode mode;
	public TacV dir;
	public double speed;
	public boolean fireAgm, fireRockets, fireGun, flare, fireHeavy, fireJdam, fireBomb, fireNuke;
	/** Low-level bomb pass (GA-6): the speed is the boost (cruise + GaPlanner.BOOST_ADD); GaPilot plays the sonic boom and vapour. */
	public boolean boost;
	/** Rocket, gun and S-25O aim points (world) in a dive; the JDAMs' GPS point at the toss release. */
	public TacV rocketAim, gunAim, heavyAim, jdamAim, bombAim, nukeAim;
	/**
	 * JH-1: the strike point itself in a dive (the target where it is now moved over the AREA_* rectangle; S-25O: by round), with no lead,
	 * drop or launch correction: GaPilot lays rockets, S-25O and gun on it through GaBallistics (the aims above only steer and gate).
	 */
	public TacV strikeAt, heavyAt;
	public String why = "";

	public GaCommand(GaMode mode, TacV dir, double speed, String why) {
		this.mode = mode;
		this.dir = dir;
		this.speed = speed;
		this.why = why;
	}
}
