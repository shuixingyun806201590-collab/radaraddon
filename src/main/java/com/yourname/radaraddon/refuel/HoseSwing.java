package com.yourname.radaraddon.refuel;

/**
 * AR-1: the hose's lag and swing - when the tanker speeds up, slows down or rolls, the hose follows half a beat late and
 * swings once or twice before settling. A damped spring on the airspeed {@code v} and on {@code g} (both in the tanker's
 * frame), stepped once per server tick at a fixed {@link #DT} (a lagging server only slows the swing, it never blows up).
 * <ul>
 * <li>The spring is on {@code v}, not on the drag {@code d = -v|v|}: d is touchy at low speed and flat at high speed, so
 * springing it flings the drogue ahead of the pod when the tanker stops (8 blocks, card review r1); springing v gives the
 * small forward swing a real hose has.</li>
 * <li>{@code g} is used as a direction: normalised, held when the sprung vector is shorter than {@link #G_MIN}, and turned
 * at most {@link #G_TURN_MAX} a tick (straight through at an exactly opposite target, about a fixed axis) - a 180 degree
 * roll swings the hose round evenly instead of flipping it 40 blocks in one tick (card review r2).</li>
 * </ul>
 * Shapes are drawn from {@link #shapeV()} and {@link #shapeG()}; call {@link #reset} when the hose is let out, the world
 * is rejoined or the ship is moved, so a jump is never fed to {@link #step}. A target that is not finite (a ship read
 * while unloading) is ignored and the last good one kept, so one bad tick never poisons the state (code review).
 * Top-level class; no game classes.
 */
public final class HoseSwing {
	public static final double DT = 0.05;
	/** Spring rate (rad/s, about a 2.5 s swing) and damping ratio (about 12 % overshoot). */
	public static final double OMEGA = 2.5, ZETA = 0.55;
	/** Below this length the sprung {@code g} is ignored and the last direction held. */
	public static final double G_MIN = 0.2;
	/** The most the hose's "down" turns in a tick (rad): 5 degrees, about 1.75 blocks at the end of 20. */
	public static final double G_TURN_MAX = Math.toRadians(5.0);
	/** An exactly opposite target: beyond this the turn is about a fixed axis. */
	static final double OPPOSITE = Math.toRadians(179.9);

	private final double[] v = new double[3], vVel = new double[3];
	private final double[] g = {0.0, -1.0, 0.0}, gVel = new double[3], gDir = {0.0, -1.0, 0.0};
	/** The last finite targets. */
	private final double[] vGood = new double[3], gGood = {0.0, -1.0, 0.0};

	public HoseSwing() {}

	/** No swing: straight to {@code vTarget} / {@code gTarget}, at rest. */
	public void reset(double[] vTarget, double[] gTarget) {
		if (HoseShape.finite(vTarget)) {
			set(vGood, vTarget);
		}
		if (HoseShape.finite(gTarget) && HoseShape.len(gTarget) > 1.0E-9) {
			set(gGood, gTarget);
		}
		vTarget = vGood;
		gTarget = gGood;
		set(v, vTarget);
		set(vVel, new double[3]);
		double m = HoseShape.len(gTarget);
		set(gDir, m > 1.0E-9 ? HoseShape.scale(gTarget, 1.0 / m) : new double[] {0.0, -1.0, 0.0});
		set(g, gDir);
		set(gVel, new double[3]);
	}

	/** One server tick toward the current airspeed and down direction. */
	public void step(double[] vTarget, double[] gTarget) {
		if (HoseShape.finite(vTarget)) {
			set(vGood, vTarget);
		}
		if (HoseShape.finite(gTarget)) {
			set(gGood, gTarget);
		}
		spring(v, vVel, vGood);
		spring(g, gVel, gGood);
		double m = HoseShape.len(g);
		double[] target = m >= G_MIN ? HoseShape.scale(g, 1.0 / m) : gDir.clone();
		turnToward(gDir, target, G_TURN_MAX);
	}

	/** The airspeed the shape is drawn with. */
	public double[] shapeV() {
		return v.clone();
	}

	/** The unit "down" the shape is drawn with. */
	public double[] shapeG() {
		return gDir.clone();
	}

	private static void spring(double[] x, double[] vel, double[] target) {
		for (int k = 0; k < 3; k++) {
			vel[k] += (-OMEGA * OMEGA * (x[k] - target[k]) - 2.0 * ZETA * OMEGA * vel[k]) * DT;
			x[k] += vel[k] * DT;
		}
	}

	/** Turns the unit vector {@code cur} toward the unit vector {@code target} by at most {@code max} radians. */
	static void turnToward(double[] cur, double[] target, double max) {
		double ang = HoseShape.angle(cur, target);
		if (ang <= max) {
			set(cur, target);
			return;
		}
		double[] axis = ang > OPPOSITE ? HoseShape.cross(cur, new double[] {0.0, 0.0, 1.0}) : HoseShape.cross(cur, target);
		if (!(HoseShape.len(axis) > 1.0E-6)) {
			axis = HoseShape.cross(cur, new double[] {1.0, 0.0, 0.0});
		}
		axis = HoseShape.scale(axis, 1.0 / HoseShape.len(axis));
		double[] side = HoseShape.cross(axis, cur);
		double c = Math.cos(max), s = Math.sin(max);
		double[] out = {cur[0] * c + side[0] * s, cur[1] * c + side[1] * s, cur[2] * c + side[2] * s};
		set(cur, HoseShape.scale(out, 1.0 / HoseShape.len(out)));
	}

	private static void set(double[] dst, double[] src) {
		dst[0] = src[0];
		dst[1] = src[1];
		dst[2] = src[2];
	}
}
