package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * LIMB-1 forward kinematics of one limb (a finger: hinge joints in a row along the base's horizontal facing).
 * <ul>
 *   <li>Frame: f = the base's facing (the limb points that way at rest), u = up, s = f × u = the limb's right.</li>
 *   <li>Joint j turns its segment against the one before it: yaw about that segment's up (positive = right, small:
 *       ±{@link #YAW_MAX}), then pitch about its right axis (positive = the tip goes up, ±{@link #PITCH_MAX}).
 *       Q<sub>j</sub> = Q<sub>j−1</sub> · R(u, −yaw<sub>j</sub>) · R(s, pitch<sub>j</sub>), Q<sub>−1</sub> = identity
 *       (segment 0 is fixed to the base).</li>
 *   <li>Joint j's pivot is the centre of its joint block: the first stays where it was built; each next one is carried by
 *       the segment before it, C<sub>j</sub> = C<sub>j−1</sub> + Q<sub>j−1</sub>·f·(k<sub>j</sub> − k<sub>j−1</sub>).</li>
 *   <li>A part entity's anchor = pivot − (0.5, 0.5, 0.5) (CranePartEntity.setPose), here relative to the base block's
 *       corner; its rotation maps the part's rest (as built) frame to the world about the pivot.</li>
 * </ul>
 * Plain doubles (CraneRigMath, quaternions {w, x, y, z}), no game classes: the offline test runs exactly this. A pose row
 * is {anchor x, y, z, q w, x, y, z} (no nested type: tick data, AGENTS.md). Top-level class.
 */
public final class LimbKinematics {
	/** Joint limits (degrees): bend up / down, small sideways. */
	public static final double PITCH_MAX = 90.0, YAW_MAX = 20.0;

	private LimbKinematics() {}

	/** Unit vector of a horizontal facing by its 2D data value (0 south +z, 1 west −x, 2 north −z, 3 east +x). */
	public static double[] forward(int facing2d) {
		return switch (Math.floorMod(facing2d, 4)) {
			case 0 -> new double[] {0.0, 0.0, 1.0};
			case 1 -> new double[] {-1.0, 0.0, 0.0};
			case 2 -> new double[] {0.0, 0.0, -1.0};
			default -> new double[] {1.0, 0.0, 0.0};
		};
	}

	/** The limb's right: f × up. */
	public static double[] right(int facing2d) {
		double[] f = forward(facing2d);
		return new double[] {-f[2], 0.0, f[0]};
	}

	/**
	 * Poses of the moving segments: {@code joints[j]} = joint j's distance from the base (cells), {@code values[2j]} =
	 * its pitch, {@code values[2j + 1]} = its yaw (degrees; clamped to the limits; missing = 0).
	 */
	public static double[][] solve(int facing2d, int[] joints, double[] values) {
		double[] f = forward(facing2d), s = right(facing2d);
		double[][] out = new double[joints.length][];
		double[] q = CraneRigMath.IDENTITY.clone();
		double cx = 0.5, cy = 0.5, cz = 0.5;
		for (int j = 0; j < joints.length; j++) {
			int step = j == 0 ? joints[0] : joints[j] - joints[j - 1];
			double[] d = CraneRigMath.rotate(q, f[0] * step, f[1] * step, f[2] * step);
			cx += d[0];
			cy += d[1];
			cz += d[2];
			double pitch = clamp(value(values, 2 * j), PITCH_MAX), yaw = clamp(value(values, 2 * j + 1), YAW_MAX);
			q = CraneRigMath.normalize(CraneRigMath.mul(q, CraneRigMath.mul(CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yaw),
					CraneRigMath.axisAngle(s[0], s[1], s[2], pitch))));
			out[j] = new double[] {cx - 0.5, cy - 0.5, cz - 0.5, q[0], q[1], q[2], q[3]};
		}
		return out;
	}

	/** Rest poses (every joint at 0): each part where it was built, not turned. */
	public static double[][] rest(int facing2d, int[] joints) {
		return solve(facing2d, joints, new double[0]);
	}

	/** Where a point of segment j's rest frame (relative to the base block corner) is in pose {@code pose}. */
	public static double[] carry(double[][] pose, int[] joints, int facing2d, int j, double rx, double ry, double rz) {
		double[] f = forward(facing2d);
		// rest pivot of joint j (centre of its block)
		double px = 0.5 + f[0] * joints[j], py = 0.5, pz = 0.5 + f[2] * joints[j];
		double[] q = {pose[j][3], pose[j][4], pose[j][5], pose[j][6]};
		double[] v = CraneRigMath.rotate(q, rx - px, ry - py, rz - pz);
		return new double[] {pose[j][0] + 0.5 + v[0], pose[j][1] + 0.5 + v[1], pose[j][2] + 0.5 + v[2]};
	}

	static double value(double[] v, int i) {
		return v != null && i < v.length && Double.isFinite(v[i]) ? v[i] : 0.0;
	}

	static double clamp(double v, double lim) {
		return Math.max(-lim, Math.min(lim, v));
	}
}
