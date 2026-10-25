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
	public String why = "";

	public GaCommand(GaMode mode, TacV dir, double speed, String why) {
		this.mode = mode;
		this.dir = dir;
		this.speed = speed;
		this.why = why;
	}
}
