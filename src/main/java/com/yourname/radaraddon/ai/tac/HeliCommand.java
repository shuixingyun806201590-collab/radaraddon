package com.yourname.radaraddon.ai.tac;

/**
 * One tick's decision of the attack-helicopter AI: the velocity to fly (world, m/s), the heading and nose pitch to hold (radians; pitch
 * NaN = the attitude the flight gives, HeliBody), which virtual weapons and why. fireAgm starts a two-round salvo (HeliPilot spaces the
 * rounds). Top-level data class.
 */
public final class HeliCommand {
	public HeliMode mode;
	public TacV vel;
	public double yaw, pitch = Double.NaN;
	public boolean fireGun, fireAgm, fireAam, fireRockets, flare;
	/** Fixed gun: a point along the nose at the target's range; rocket aim (rseji-rk). */
	public TacV gunAim, rocketAim;
	public String why = "";

	public HeliCommand(HeliMode mode, TacV vel, double yaw, String why) {
		this.mode = mode;
		this.vel = vel;
		this.yaw = yaw;
		this.why = why;
	}
}
