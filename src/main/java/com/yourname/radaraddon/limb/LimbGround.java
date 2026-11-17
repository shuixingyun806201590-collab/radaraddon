package com.yourname.radaraddon.limb;

/**
 * LIMB-3 R2: what one walking leg knows of the ground this tick, sampled by the caller (the base block entity in the
 * world, the offline walker in its height map) for {@link LimbLegControl#terrain}. Heights are world y; reaches are
 * along the leg from its hip to where the foot centre would rest on that ground, the body as it is now (a tilted or
 * low body's legs reach less far than the heights say). NaN = unknown / not loaded.
 * Plain mutable fields (tick data). Pure (no game classes). Top-level class.
 */
public final class LimbGround {
	/** Ground under the foot now, where it will land. */
	public double now = Double.NaN, land = Double.NaN;
	/** The ship's legs' ground plane (LimbAdapt#plane): its average, its height at this leg, the deepest leg's need. */
	public double ref = Double.NaN, plane = Double.NaN, deep = Double.NaN;
	/** How far this hip is below the hips' centroid (world height; + = lower). */
	public double below;
	/** The slope the body follows (per block forward, LimbAdapt#plane; 0 = level). */
	public double slope;
	/** R3c: the body's pitch asked (slope per block forward, + nose up, LimbPose#slope; 0 = level). */
	public double pitch;
	/** R3c: the plane's height at this leg's hip (LimbAdapt#planeAt(double[], double, double); NaN = {@link #plane}). */
	public double planeHip = Double.NaN;
	/**
	 * R3c: how much wider (blocks) a standing leg's band around its reach is (LimbAdapt#stand: SLACK above, PRESS into its
	 * ground; 0 = as always) - LimbPose#REACH_BAND during a pitch move.
	 */
	public double reachBand;
	/** This foot's load last tick: normal force over the ship's weight / legs (NaN = unknown). */
	public double load = Double.NaN;
	/** Reach to the ground under the foot now, where it will land. */
	public double reachNow = Double.NaN, reachLand = Double.NaN;
	/**
	 * Reaches along the swing's path (LimbAdapt#PATH_SAMPLES, at LimbAdapt#pathAt of the way from the foot to where it
	 * lands): to the highest ground within the foot's radius of each point.
	 */
	public final double[] path = new double[LimbAdapt.PATH_SAMPLES];

	/** Column tops along the foot's path around the plain landing (LimbAdapt#HOLD_SAMPLES at LimbAdapt#holdAt; NaN = not sampled). */
	public final double[] hold = new double[LimbAdapt.HOLD_SAMPLES];

	public LimbGround() {
		java.util.Arrays.fill(path, Double.NaN);
		java.util.Arrays.fill(hold, Double.NaN);
	}

	public LimbGround ground(double now, double land) {
		this.now = now;
		this.land = land;
		return this;
	}

	public LimbGround legs(double ref, double plane, double deep, double below) {
		this.ref = ref;
		this.plane = plane;
		this.deep = deep;
		this.below = below;
		return this;
	}

	public LimbGround reach(double now, double land) {
		this.reachNow = now;
		this.reachLand = land;
		return this;
	}
}
