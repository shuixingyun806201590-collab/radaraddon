package com.yourname.radaraddon.airc;

/**
 * AIRC-2a: what the flooding network is solved with. Heads are metres of water, volumes m3, gas amounts "m3 at one atmosphere".
 * Immutable, top-level; the numerical constants have the values the design was checked with and are fields only so a check can
 * move them.
 */
public final class AircParams {
	/** Gravity, m/s2. */
	public final double g;
	/** Discharge coefficient of an opening (sharp-edged orifice). */
	public final double cd;
	/** One atmosphere as a head of water, m. */
	public final double atmHead;
	/** How fast trapped air seeps away: its gauge pressure falls by 1/e in this many seconds; +infinity = airtight. */
	public final double airLeakSeconds;
	/** The coefficient of the exchange flow through an opening with water above and gas below (water glugs down, gas up). */
	public final double exchange;

	/** Of a pool's volume per metre of head: what a full (or dry) pool stores, so its head stays an unknown. */
	public final double slot = 1.0e-7;
	/** Of a pool's volume: the floor under a gas volume, so a pressure is defined with no gas at all. */
	public final double gasFloor = 1.0e-6;
	/** Metres: an opening lying flat is taken to span this much height, so the flow does not switch inside a step. */
	public final double band = 0.05;
	/** Under this head difference (m) the square root law is replaced by a straight line through zero. */
	public final double smallHead = 1.0e-6;
	/** Metres of head a piece of the network may be over its edge by and stay in use; not under what a solve is exact to. */
	public final double deadBand = 1.0e-7;
	/**
	 * Solves in a row that leave pieces failed, each changing all of them at once, before the pieces are changed one at a time
	 * along a straight line; and the most solves a step may take in all.
	 */
	public final int jointSolves, maxSolves;
	/** Changes at one point of the line without moving before the step gives up. */
	public final int maxStuck = 40;
	/** How often the pressure a squeezed gas is solved with may be corrected in a step. */
	public final int maxRefines = 6;
	public final double refineHead = 1.0e-6, refineShare = 0.02;
	/** Of a pool's volume (and of the gas): a step that changes less than this has changed nothing. */
	public final double quiet = 1.0e-12;

	public AircParams(double g, double cd, double atmHead, double airLeakSeconds, double exchange) {
		this(g, cd, atmHead, airLeakSeconds, exchange, 8, 64);
	}

	/** With the limits on the solves of a step as given (the checks starve a step with them). */
	public AircParams(double g, double cd, double atmHead, double airLeakSeconds, double exchange, int jointSolves, int maxSolves) {
		this.jointSolves = jointSolves;
		this.maxSolves = maxSolves;
		if (!(g > 0) || !(cd > 0) || !(atmHead > 0) || !(airLeakSeconds > 0) || !(exchange >= 0)) {
			throw new IllegalArgumentException("params " + g + "," + cd + "," + atmHead + "," + airLeakSeconds + "," + exchange);
		}
		this.g = g;
		this.cd = cd;
		this.atmHead = atmHead;
		this.airLeakSeconds = airLeakSeconds;
		this.exchange = exchange;
	}

	/** g as given, the other values the defaults: cd 0.6, an atmosphere of 10 m, the leak as given, exchange 0.055. */
	public static AircParams of(double g, double airLeakSeconds) {
		return new AircParams(g, 0.6, 10.0, airLeakSeconds, 0.055);
	}
}
