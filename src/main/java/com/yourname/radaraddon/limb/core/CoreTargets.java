package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a: what the planner (server tick) hands the hull controller (every physics step): the mode, the centre of
 * mass's height target (world y), the body's up target (world unit), velocity (world x / z) and yaw rate (rad/s about
 * world up) targets, a jump's take-off speed and the lowest a landing may fold to; per foot: planted (a world anchor it
 * pushes from), ready (in the air, legs reaching down - plants itself where it touches its ground), its hip (body frame)
 * and reach (a planted foot the hip has left behind pushes nothing). Immutable once built. Top-level class.
 */
public final class CoreTargets {
	public static final int NORMAL = 0, PUSH = 1, AIR = 2, LAND = 3, LIE = 4;
	public static final int FOOT_SWING = 0, FOOT_PLANTED = 1, FOOT_READY = 2, FOOT_LOST = 3;

	public final int mode;
	public final double yRef, vTakeoff, yLandMin, wyT;
	public final double[] upT, vT;
	public final int[] foot;
	public final double[][] anchor, hipB, readyB;
	public final double[] reach, ground;
	/** How far above its ground a READY foot may be and still count as touching (walking touchdown: generous; a jump's landing: none). */
	public final double[] readyTol;

	public CoreTargets(int mode, double yRef, double[] upT, double[] vT, double wyT, double vTakeoff, double yLandMin, int[] foot,
			double[][] anchor, double[][] hipB, double[] reach, double[][] readyB, double[] ground, double[] readyTol) {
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
	}
}
