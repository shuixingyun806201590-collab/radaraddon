package com.yourname.radaraddon.limb;

/**
 * LIMB-3: one walk (or stand) for every leg of a walker, worked out once so all of them share it (a leg alone has no gait).
 * Input per leg: its facing, its rest hip pivot and its {@link LimbLeg#length} (all in one rigid frame: the ship's
 * shipyard, block coordinates). Output per leg: phase, direction (+1 facing the walking direction, −1 facing back),
 * stand height; shared: stride, lift, cycle.
 * <ul>
 *   <li>Roles: front / right from the hip relative to the hips' centroid along the walking direction and its right.</li>
 *   <li>Sizes from the shortest leg: stride {@link LimbGait#STRIDE}, lift {@link LimbGait#LIFT} of it. Every foot stands
 *       on one ground plane g (body frame): each leg reaches {@link LimbGait#HEIGHT} of its own length below its hip at
 *       most, g = the highest of those, height<sub>i</sub> = hip<sub>i</sub> − g.</li>
 *   <li>Walking needs every leg facing the walking direction or straight back (the legs swing in their own plane), no hip
 *       within {@link #MIDDLE} of the centre lines (front or back, left or right must be clear) and a leg in each of the
 *       four corners. Standing needs none of that.</li>
 *   <li>Speed (m/s): clamped to [{@link #SPEED_MIN}, what {@link LimbGait#MIN_CYCLE} allows]; {@link #speed} is what the
 *       walk will do.</li>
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
	public final double[] phase, height;
	public final int[] dir;

	private LimbWalkPlan(int error, int errorLeg, double stride, double lift, double cycleTicks, double speed, double[] phase,
			double[] height, int[] dir) {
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
		int n = facing2d.length;
		if (n == 0 || hips.length != n || lengths.length != n) {
			return fail(NO_LEGS, -1);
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
		if (!walking) {
			return new LimbWalkPlan(OK, -1, stride, lift, Double.POSITIVE_INFINITY, 0.0, phase, height, dir);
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
			boolean front = along > 0, right = side > 0;
			corners |= 1 << ((front ? 2 : 0) + (right ? 1 : 0));
			phase[i] = LimbGait.phase(pattern, front, right);
		}
		if (corners != 15) {
			return fail(CORNERS, -1);
		}
		double fastest = stride / (LimbGait.duty(pattern) * LimbGait.MIN_CYCLE);
		double v = Math.max(SPEED_MIN, Math.min(fastest, Double.isFinite(speed) ? speed : SPEED_MIN));
		double cycle = LimbGait.cycleSeconds(pattern, stride, v);
		return new LimbWalkPlan(OK, -1, stride, lift, cycle * 20.0, stride / (LimbGait.duty(pattern) * cycle), phase, height, dir);
	}

	private static LimbWalkPlan fail(int error, int leg) {
		return new LimbWalkPlan(error, leg, 0, 0, Double.POSITIVE_INFINITY, 0, new double[0], new double[0], new int[0]);
	}
}
