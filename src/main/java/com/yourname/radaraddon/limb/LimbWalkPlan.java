package com.yourname.radaraddon.limb;

/**
 * LIMB-3: one walk (or stand) for every leg of a walker, worked out once so all of them share it (a leg alone has no gait).
 * Input per leg: its facing, its rest hip pivot and its {@link LimbLeg#length} (all in one rigid frame: the ship's
 * shipyard, block coordinates). Output per leg: phase, direction (+1 facing the walking direction, −1 facing back),
 * stand height; shared: stride, lift, cycle, duty.
 * <ul>
 *   <li>Roles: front / right from the hip relative to the hips' centroid along the walking direction and its right.</li>
 *   <li>Sizes from the shortest leg: lift {@link LimbGait#LIFT} of it (R1: up to {@link LimbGait#LIFT_FAST} more as the trot
 *       turns fast). Every foot stands on one ground plane g (body
 *       frame): each leg reaches {@link LimbGait#HEIGHT} of its own length below its hip at most, g = the highest of
 *       those, height<sub>i</sub> = hip<sub>i</sub> − g.</li>
 *   <li>Stride and cycle from the speed (R1, user 11-17 「能否让他跑的更快」): slow - stride {@link LimbGait#STRIDE} of the
 *       shortest leg, the cycle as long as the speed needs; faster - the cycle stays at {@link LimbGait#MIN_CYCLE} and the
 *       stride grows up to {@link LimbGait#STRIDE_MAX}; faster still - the cycle shortens until a joint target would move
 *       more than {@link LimbGait#JOINT_TICK_MAX} in a tick on some leg ({@link LimbGait#jointStep}: the servo could not
 *       follow and the feet would land late). The trot's duty drops with speed ({@link LimbGait#duty(int, double, double)}).
 *       LIMB-3 capped the cycle at 1.6 s with the short stride: 1.15 m/s.</li>
 *   <li>Walking needs every leg facing the walking direction or straight back (the legs swing in their own plane), no hip
 *       within {@link #MIDDLE} of the centre lines (front or back, left or right must be clear) and a leg in each of the
 *       four corners. Standing needs none of that.</li>
 *   <li>Speed (m/s): clamped to [{@link #SPEED_MIN}, what the joints allow]; {@link #speed} is what the walk will do.</li>
 * </ul>
 * Pure (no game classes). Top-level class.
 */
public final class LimbWalkPlan {
	public static final int OK = 0, NO_LEGS = 1, SIDEWAYS = 2, MIDDLE_LEG = 3, CORNERS = 4;
	public static final double MIDDLE = 0.5, SPEED_MIN = 0.05;

	public final int error;
	/** The leg in error (index), −1 none. */
	public final int errorLeg;
	public final double stride, lift, cycleTicks, speed;
	/** Share of the cycle a foot is down (R1: the trot's by speed). */
	public final double duty;
	public final double[] phase, height;
	public final int[] dir;
	/** R2: ticks the walk takes to start / stop ({@link LimbGait#rampTicks}). */
	public final double rampTicks;
	/** R2: each hip from the hips' centroid along the walking direction and to its right (turning, LimbAdapt#steer). */
	public final double[] along, side;
	/** R2: the longest stride a leg may take (turning: the outer legs). */
	public final double strideMax;
	private final int pattern;

	private LimbWalkPlan(int error, int errorLeg, int pattern, double stride, double lift, double cycleTicks, double speed, double duty,
			double[] phase, double[] height, int[] dir, double[] along, double[] side, double strideMax) {
		this.pattern = pattern;
		this.strideMax = strideMax;
		this.duty = duty;
		this.rampTicks = LimbGait.rampTicks(cycleTicks, speed);
		this.along = along;
		this.side = side;
		this.error = error;
		this.errorLeg = errorLeg;
		this.stride = stride;
		this.lift = lift;
		this.cycleTicks = cycleTicks;
		this.speed = speed;
		this.phase = phase;
		this.height = height;
		this.dir = dir;
	}

	public boolean ok() {
		return error == OK;
	}

	/**
	 * A plan: {@code pattern} STAND (walkFacing ignored), TROT or CRAWL at {@code speed} m/s toward {@code walkFacing2d};
	 * per leg {@code facing2d[i]}, {@code hips[i]} {x, y, z}, {@code lengths[i]}.
	 */
	public static LimbWalkPlan of(int pattern, double speed, int walkFacing2d, int[] facing2d, double[][] hips, double[] lengths) {
		LimbLeg[] legs = new LimbLeg[lengths.length];
		for (int i = 0; i < legs.length; i++) {
			legs[i] = new LimbLeg(lengths[i] / 2, lengths[i] / 2, 0.0, 0.0, new double[3], new double[3]);
		}
		return of(pattern, speed, walkFacing2d, facing2d, hips, legs);
	}

	/** As {@link #of(int, double, int, int[], double[][], double[])} with each leg's own geometry (its joints' speed). */
	public static LimbWalkPlan of(int pattern, double speed, int walkFacing2d, int[] facing2d, double[][] hips, LimbLeg[] legs) {
		int n = facing2d.length;
		if (n == 0 || hips.length != n || legs.length != n) {
			return fail(NO_LEGS, -1);
		}
		double[] lengths = new double[n];
		for (int i = 0; i < n; i++) {
			lengths[i] = legs[i].length();
		}
		double shortest = Double.POSITIVE_INFINITY, ground = Double.NEGATIVE_INFINITY, cx = 0, cz = 0;
		for (int i = 0; i < n; i++) {
			shortest = Math.min(shortest, lengths[i]);
			ground = Math.max(ground, hips[i][1] - LimbGait.HEIGHT * lengths[i]);
			cx += hips[i][0] / n;
			cz += hips[i][2] / n;
		}
		double[] height = new double[n], phase = new double[n];
		int[] dir = new int[n];
		for (int i = 0; i < n; i++) {
			height[i] = hips[i][1] - ground;
			dir[i] = 1;
		}
		double stride = LimbGait.STRIDE * shortest, lift = LimbGait.LIFT * shortest;
		boolean walking = pattern == LimbGait.TROT || pattern == LimbGait.CRAWL;
		double[] alongs = new double[n], sides = new double[n];
		if (!walking) {
			return new LimbWalkPlan(OK, -1, pattern, stride, lift, Double.POSITIVE_INFINITY, 0.0, LimbGait.duty(pattern), phase, height, dir,
					alongs, sides, LimbGait.STRIDE_MAX * shortest);
		}
		double[] f = LimbKinematics.forward(walkFacing2d), r = LimbKinematics.right(walkFacing2d);
		int corners = 0;
		for (int i = 0; i < n; i++) {
			int d = Math.floorMod(facing2d[i] - walkFacing2d, 4);
			if (d == 1 || d == 3) {
				return fail(SIDEWAYS, i);
			}
			dir[i] = d == 0 ? 1 : -1;
			double along = (hips[i][0] - cx) * f[0] + (hips[i][2] - cz) * f[2];
			double side = (hips[i][0] - cx) * r[0] + (hips[i][2] - cz) * r[2];
			if (Math.abs(along) < MIDDLE || Math.abs(side) < MIDDLE) {
				return fail(MIDDLE_LEG, i);
			}
			alongs[i] = along;
			sides[i] = side;
			boolean front = along > 0, right = side > 0;
			corners |= 1 << ((front ? 2 : 0) + (right ? 1 : 0));
			phase[i] = LimbGait.phase(pattern, front, right);
		}
		if (corners != 15) {
			return fail(CORNERS, -1);
		}
		double v = Math.max(SPEED_MIN, Double.isFinite(speed) ? speed : SPEED_MIN);
		double duty = LimbGait.duty(pattern, v, shortest), comfort = LimbGait.MIN_CYCLE * 20.0;
		double fast = pattern == LimbGait.TROT ? (LimbGait.duty(pattern) - duty) / (LimbGait.duty(pattern) - LimbGait.DUTY_FAST) : 0.0;
		lift *= 1.0 + LimbGait.LIFT_FAST * Math.max(0.0, Math.min(1.0, fast));
		double cycle = stride / (duty * v) * 20.0;
		if (cycle < comfort) {
			stride = Math.min(LimbGait.STRIDE_MAX * shortest, v * duty * comfort / 20.0);
			cycle = stride / (duty * v) * 20.0;
		}
		cycle = Math.max(cycle, leastCycle(pattern, duty, cycle, stride, lift, height, legs));
		return new LimbWalkPlan(OK, -1, pattern, stride, lift, cycle, stride / (duty * cycle / 20.0), duty, phase, height, dir, alongs, sides,
				LimbGait.STRIDE_MAX * shortest);
	}

	/** R2: leg {@code i}'s gait from this plan (straight, no turn, flat ground). */
	public LimbGaitParams params(int i) {
		LimbGaitParams g = new LimbGaitParams();
		g.pattern = pattern;
		g.duty = duty;
		g.cycleTicks = cycleTicks;
		g.rampTicks = rampTicks;
		g.phase = i < phase.length ? phase[i] : 0.0;
		g.dir = i < dir.length ? dir[i] : 1;
		g.stride = stride;
		g.lift = lift;
		g.height = i < height.length ? height[i] : 0.0;
		g.speed = speed;
		g.along = i < along.length ? along[i] : 0.0;
		g.side = i < side.length ? side[i] : 0.0;
		for (int k = 0; k < along.length; k++) {
			g.reachAlong = Math.max(g.reachAlong, Math.abs(along[k]));
			g.reachSide = Math.max(g.reachSide, Math.abs(side[k]));
		}
		g.strideMax = strideMax;
		return g;
	}

	/**
	 * Shortest cycle (ticks, from {@code from} up, half-tick steps) every leg's joints can follow at this stride: no joint
	 * target moves more than {@link LimbGait#JOINT_TICK_MAX} in a tick.
	 */
	static double leastCycle(int pattern, double duty, double from, double stride, double lift, double[] height, LimbLeg[] legs) {
		double t = Math.max(6.0, from);
		for (; t < 400.0; t += 0.5) {
			boolean ok = true;
			for (int i = 0; i < legs.length && ok; i++) {
				ok = LimbGait.jointStep(pattern, duty, t, stride, lift, height[i], legs[i]) <= LimbGait.JOINT_TICK_MAX;
			}
			if (ok) {
				return t;
			}
		}
		return t;
	}

	private static LimbWalkPlan fail(int error, int leg) {
		return new LimbWalkPlan(error, leg, LimbGait.OFF, 0, 0, Double.POSITIVE_INFINITY, 0, 0, new double[0], new double[0], new int[0],
				new double[0], new double[0], 0.0);
	}
}
