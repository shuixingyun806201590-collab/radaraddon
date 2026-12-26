package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a: what the planner (server tick) hands the hull controller (every physics step): the mode, the centre of
 * mass's height target (world y), the body's up target (world unit), velocity (world x / z) and yaw rate (rad/s about
 * world up) targets, a jump's take-off speed and the lowest a landing may fold to; per foot: planted (a world anchor it
 * pushes from), ready (in the air, legs reaching down - plants itself where it touches its ground), its hip (body frame)
 * and reach (a planted foot the hip has left behind pushes nothing); and when a planted foot lifts and when its swing
 * ends ({@link #liftAt}, {@link #readyAt}: the gait clock's times, which the physics step keeps to the step - the planner
 * runs at 20 Hz, a swing at 20 m/s lasts 0.1 s). Immutable once built. Top-level class.
 */
public final class CoreTargets {
	public static final int NORMAL = 0, PUSH = 1, AIR = 2, LAND = 3, LIE = 4;
	public static final int FOOT_SWING = 0, FOOT_PLANTED = 1, FOOT_READY = 2, FOOT_LOST = 3;

	public final int mode;
	public S50Flight flight;
	public boolean crossSlope, dash, compress;
	public boolean limp;
    public double brakeAccel;
	public final double yRef, vTakeoff, yLandMin, wyT;
	public final double[] upT, vT;
	public final int[] foot;
	public final double[][] anchor, hipB, readyB;
	public final double[] reach, ground;
	/** How far above its ground a READY foot may be and still count as touching (walking touchdown: generous; a jump's landing: none). */
	public final double[] readyTol;
	/** A foot planted now stops pushing at {@code liftAt} and reaches for its ground from {@code readyAt} (+inf: no step planned). */
	public final double[] liftAt, readyAt;
	/** LIMB-9: each planted foot's surface normal (world unit; null, or a null row: up). Set by the planner. */
	public double[][] normal;
	/** LIMB-9: a READY foot's surface {point x, y, z, normal x, y, z} (null row: the old ground height). */
	public double[][] surf;
	/** LIMB-9: the height is held along this unit normal at {@link #hD} (null: world up at {@link #yRef}). */
	public double[] hN;
	public double hD;
	/** LIMB-9 (U15): landing from a fall - the hull rights itself (CoreHull#right) on top of what its feet do. */
	public boolean right;
	/** U15: how fast the hull is turned upright (rad/s; 0: slowly). */
	public double rightRate;

	public CoreTargets(int mode, double yRef, double[] upT, double[] vT, double wyT, double vTakeoff, double yLandMin, int[] foot,
			double[][] anchor, double[][] hipB, double[] reach, double[][] readyB, double[] ground, double[] readyTol,
			double[] liftAt, double[] readyAt) {
		this.mode = mode;
		this.yRef = yRef;
		this.upT = upT;
		this.vT = vT;
		this.wyT = wyT;
		this.vTakeoff = vTakeoff;
		this.yLandMin = yLandMin;
		this.foot = foot;
		this.anchor = anchor;
		this.hipB = hipB;
		this.reach = reach;
		this.readyB = readyB;
		this.ground = ground;
		this.readyTol = readyTol;
		this.liftAt = liftAt;
		this.readyAt = readyAt;
	}

	/** Foot {@code i}'s state at physics time {@code now}: the planner's, moved on along the step it planned. */
	public int footAt(int i, double now) {
		int f = foot[i];
		if (f != FOOT_PLANTED && f != FOOT_SWING) {
			return f;
		}
		if (f == FOOT_PLANTED && now < liftAt[i]) {
			return FOOT_PLANTED;
		}
		return now < readyAt[i] ? FOOT_SWING : FOOT_READY;
	}
}
