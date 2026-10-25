package com.yourname.radaraddon.ai.tac;

/**
 * One tick's decision: where to point (world unit vector) at what speed (m/s), which virtual weapons to fire, and why. The glue writes
 * dir / speed through TaovAirFlightBridge (owner PROGRAM) and fires the weapons. Top-level data class.
 */
public final class TacCommand {
	public TacMode mode;
	public TacV dir;
	public double speed;
	public boolean fireFar, fireClose, fireGun, flare;
	/** Gun aim point (world) when fireGun; also the steering lead point in GUNS. */
	public TacV gunAim;
	public String why = "";

	public TacCommand(TacMode mode, TacV dir, double speed, String why) {
		this.mode = mode;
		this.dir = dir;
		this.speed = speed;
		this.why = why;
	}
}
