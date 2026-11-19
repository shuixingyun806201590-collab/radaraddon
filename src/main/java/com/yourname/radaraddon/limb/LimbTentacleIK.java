package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * LIMB-10 (user 11-18 「机械肢要能支持超过10个甚至20个的关节」): inverse kinematics of a tentacle - any number of hinges, each
 * turning as {@link LimbKinematics} does (yaw about the previous segment's up ±{@link LimbKinematics#YAW_MAX}, then pitch about
 * its right within the hinge's limits), so the claw's grip point reaches a target. Damped least squares over every hinge's
 * yaw and pitch ({@link #solve}): the bend spreads along the whole arm (LIMB-10 offline: cyclic coordinate descent curled the
 * last hinges and stuck on a quarter of the reachable targets of a 20-hinge arm). A few steps a call (a tick), seeded with
 * the angles now: the arm moves smoothly between ticks. With an approach direction (the claw pointing that way: from above
 * for a grab, into a wall for a hold) the claw's pointing is part of the error. Out of reach: the nearest it gets (stretched
 * toward it), never diverging. Frame: blocks relative to the base block's corner, the base's own (a ship's: its shipyard).
 * Pure (no game classes): the offline test (tools/ai/limb/TentacleIkTest.java) runs exactly this. Top-level class.
 */
public final class LimbTentacleIK {
	/** Steps a call; the most a joint turns a step (degrees); the most error a step aims at (blocks); damping (blocks). */
	public static final int ROUNDS = 16;
	public static final double STEP_DEG = 8.0, ERR_MAX = 1.5, DAMP = 0.6;
	/** Weight of the claw's pointing against the grip point's place (blocks per radian). */
	public static final double W_TURN = 2.0;
	/** The claw's grip point: this far ahead of its cell's centre along the limb (blocks; between the closed blades' tips). */
	public static final double GRIP_AHEAD = 0.45;

	private LimbTentacleIK() {}

	/** The grip point of a claw in limb cell {@code clawCell} ({k, a, b}), rest frame relative to the base block's corner. */
	public static double[] gripRest(int facing2d, int[] clawCell) {
		double[] f = LimbKinematics.forward(facing2d), s = LimbKinematics.right(facing2d);
		double k = clawCell[0] + GRIP_AHEAD, a = clawCell[1], b = clawCell[2];
		return new double[] {0.5 + f[0] * k + s[0] * a, 0.5 + b, 0.5 + f[2] * k + s[2] * a};
	}

	/**
	 * Forward kinematics: each hinge's pivot {@code w[j]} and the frame before its turn {@code pre[j]} (quaternions
	 * {w, x, y, z}; either array may be null); returns the grip point and the claw's pointing {x, y, z, dx, dy, dz} (the
	 * point as LimbKinematics#carry puts it).
	 */
	public static double[] forward(int facing2d, int[][] hinges, double[] values, double[] gripRest, double[][] w, double[][] pre) {
		double[] s = LimbKinematics.right(facing2d), f = LimbKinematics.forward(facing2d);
		double[] q = CraneRigMath.IDENTITY.clone();
		double[] at = null, prev = null;
		for (int j = 0; j < hinges.length; j++) {
			double[] p = LimbKinematics.pivot(facing2d, hinges[j]);
			if (j == 0) {
				at = p.clone();
			} else {
				double[] d = CraneRigMath.rotate(q, p[0] - prev[0], p[1] - prev[1], p[2] - prev[2]);
				at[0] += d[0];
				at[1] += d[1];
				at[2] += d[2];
			}
			prev = p;
			if (w != null) {
				w[j] = at.clone();
			}
			if (pre != null) {
				pre[j] = q.clone();
			}
			q = CraneRigMath.normalize(CraneRigMath.mul(q, CraneRigMath.mul(CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yaw(values, j, hinges[j])),
					CraneRigMath.axisAngle(s[0], s[1], s[2], pitch(values, j, hinges[j])))));
		}
		double[] g = CraneRigMath.rotate(q, gripRest[0] - prev[0], gripRest[1] - prev[1], gripRest[2] - prev[2]);
		double[] d = CraneRigMath.rotate(q, f[0], f[1], f[2]);
		return new double[] {at[0] + g[0], at[1] + g[1], at[2] + g[2], d[0], d[1], d[2]};
	}

	/** A warm solve this far off (blocks) is tried again from the straight limb; that is kept when better by RESTART_GAIN. */
	public static final double RESTART_ERR = 1.0, RESTART_GAIN = 0.5;

	/**
	 * One tick's solve (LimbTentacle): {@link #solve} from the joints as they are; when that stays more than
	 * {@link #RESTART_ERR} off, once more from the straight limb, kept when nearer by {@link #RESTART_GAIN} (real client 11-18:
	 * from a folded pose the warm start sat in a local minimum 6.93 short of a nearly straight reach, tick after tick). In place.
	 */
	public static double solveTick(int facing2d, int[][] hinges, double[] gripRest, double[] values, double[] target, double[] approach) {
		double r = solve(facing2d, hinges, gripRest, values, target, approach);
		if (!(r > RESTART_ERR)) {
			return r;
		}
		double[] fresh = new double[values.length];
		double rf = solve(facing2d, hinges, gripRest, fresh, target, approach);
		if (rf + RESTART_GAIN < r) {
			System.arraycopy(fresh, 0, values, 0, values.length);
			return rf;
		}
		return r;
	}

	/**
	 * Turns {@code values} (pitch, yaw per hinge, degrees; in place) so the grip point comes toward {@code target}; with
	 * {@code approach} (unit, or null) the claw pointing that way: {@link #ROUNDS} damped least-squares steps, each at most
	 * {@link #STEP_DEG} a joint and aiming at most {@link #ERR_MAX} blocks of the error, clamped to the limits. Returns how
	 * far the grip point is from the target after.
	 */
	public static double solve(int facing2d, int[][] hinges, double[] gripRest, double[] values, double[] target, double[] approach) {
		int n = hinges.length;
		if (n == 0 || values.length < 2 * n || !finite(target)) {
			return Double.POSITIVE_INFINITY;
		}
		int m = approach != null ? 6 : 3;
		double[][] w = new double[n][], up = new double[n][], right = new double[n][];
		double[][] jac = new double[m][2 * n];
		double[] e = new double[m];
		for (int r = 0; r < ROUNDS; r++) {
			double[] tip = axes(facing2d, hinges, values, gripRest, w, up, right);
			e[0] = target[0] - tip[0];
			e[1] = target[1] - tip[1];
			e[2] = target[2] - tip[2];
			double el = Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]);
			if (el > ERR_MAX) {
				e[0] *= ERR_MAX / el;
				e[1] *= ERR_MAX / el;
				e[2] *= ERR_MAX / el;
			}
			double eo = 0.0;
			if (m == 6) {
				// the turn taking the claw's pointing to the approach (small angles: d x a), weighted
				double[] d = {tip[3], tip[4], tip[5]};
				double[] c = {d[1] * approach[2] - d[2] * approach[1], d[2] * approach[0] - d[0] * approach[2], d[0] * approach[1] - d[1] * approach[0]};
				double cl = Math.sqrt(dot(c, c));
				if (dot(d, approach) < 0.0 && cl > 1.0e-9) {
					c = new double[] {c[0] / cl, c[1] / cl, c[2] / cl};   // over 90 degrees off: a full-size turn about the same axis
				}
				e[3] = W_TURN * c[0];
				e[4] = W_TURN * c[1];
				e[5] = W_TURN * c[2];
				eo = Math.sqrt(dot(c, c));
			}
			if (el < 1.0e-3 && eo < 1.0e-3) {
				break;
			}
			for (int j = 0; j < n; j++) {
				double[] rp = {tip[0] - w[j][0], tip[1] - w[j][1], tip[2] - w[j][2]};
				// pitch: +d turns the subtree about right; yaw: +d turns it about -up (Q = pre · R(up, -yaw) · R(right, pitch))
				column(jac, 2 * j, right[j], rp, m);
				column(jac, 2 * j + 1, new double[] {-up[j][0], -up[j][1], -up[j][2]}, rp, m);
			}
			double[] y = dampedSolve(jac, e, m, 2 * n, DAMP);
			if (y == null) {
				break;
			}
			for (int k = 0; k < 2 * n; k++) {
				double dk = 0.0;
				for (int i = 0; i < m; i++) {
					dk += jac[i][k] * y[i];
				}
				double step = Math.max(-STEP_DEG, Math.min(STEP_DEG, Math.toDegrees(dk)));
				int[] h = hinges[k / 2];
				values[k] = (k & 1) == 0 ? LimbKinematics.clamp(pitch(values, k / 2, h) + step, LimbKinematics.pitchMin(h), LimbKinematics.pitchMax(h))
						: LimbKinematics.clamp(yaw(values, k / 2, h) + step, -LimbKinematics.YAW_MAX, LimbKinematics.YAW_MAX);
			}
		}
		double[] tip = forward(facing2d, hinges, values, gripRest, null, null);
		return Math.sqrt(sq(tip[0] - target[0]) + sq(tip[1] - target[1]) + sq(tip[2] - target[2]));
	}

	/** Jacobian column {@code k}: a turn about unit {@code axis} through a pivot {@code rp} back from the grip point - its move (axis × rp) and, for 6 rows, the turn. */
	private static void column(double[][] jac, int k, double[] axis, double[] rp, int m) {
		jac[0][k] = axis[1] * rp[2] - axis[2] * rp[1];
		jac[1][k] = axis[2] * rp[0] - axis[0] * rp[2];
		jac[2][k] = axis[0] * rp[1] - axis[1] * rp[0];
		if (m == 6) {
			jac[3][k] = W_TURN * axis[0];
			jac[4][k] = W_TURN * axis[1];
			jac[5][k] = W_TURN * axis[2];
		}
	}

	/** y with (J·Jᵀ + λ²I)·y = e (m x m, Gauss-Jordan with partial pivoting); null when singular. */
	static double[] dampedSolve(double[][] jac, double[] e, int m, int cols, double lambda) {
		double[][] a = new double[m][m + 1];
		for (int i = 0; i < m; i++) {
			for (int k = 0; k < m; k++) {
				double sum = 0.0;
				for (int c = 0; c < cols; c++) {
					sum += jac[i][c] * jac[k][c];
				}
				a[i][k] = sum + (i == k ? lambda * lambda : 0.0);
			}
			a[i][m] = e[i];
		}
		for (int c = 0; c < m; c++) {
			int p = c;
			for (int i = c + 1; i < m; i++) {
				if (Math.abs(a[i][c]) > Math.abs(a[p][c])) {
					p = i;
				}
			}
			if (Math.abs(a[p][c]) < 1.0e-12) {
				return null;
			}
			double[] t = a[c];
			a[c] = a[p];
			a[p] = t;
			for (int i = 0; i < m; i++) {
				if (i != c) {
					double f = a[i][c] / a[c][c];
					for (int k = c; k <= m; k++) {
						a[i][k] -= f * a[c][k];
					}
				}
			}
		}
		double[] y = new double[m];
		for (int i = 0; i < m; i++) {
			y[i] = a[i][m] / a[i][i];
		}
		return y;
	}

	/** {@link #forward} plus each hinge's pivot, frame up (before its yaw) and right (after its yaw), all in the limb's frame. */
	static double[] axes(int facing2d, int[][] hinges, double[] values, double[] gripRest, double[][] w, double[][] up, double[][] right) {
		double[][] pre = new double[hinges.length][];
		double[] tip = forward(facing2d, hinges, values, gripRest, w, pre);
		double[] s = LimbKinematics.right(facing2d);
		for (int j = 0; j < hinges.length; j++) {
			up[j] = CraneRigMath.rotate(pre[j], 0.0, 1.0, 0.0);
			double[] qy = CraneRigMath.mul(pre[j], CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yaw(values, j, hinges[j])));
			right[j] = CraneRigMath.rotate(qy, s[0], s[1], s[2]);
		}
		return tip;
	}

	static double pitch(double[] values, int j, int[] hinge) {
		double p = 2 * j < values.length ? values[2 * j] : 0.0;
		return LimbKinematics.clamp(Double.isFinite(p) ? p : 0.0, LimbKinematics.pitchMin(hinge), LimbKinematics.pitchMax(hinge));
	}

	static double yaw(double[] values, int j, int[] hinge) {
		double y = 2 * j + 1 < values.length ? values[2 * j + 1] : 0.0;
		return LimbKinematics.clamp(Double.isFinite(y) ? y : 0.0, -LimbKinematics.YAW_MAX, LimbKinematics.YAW_MAX);
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static double sq(double x) {
		return x * x;
	}

	private static boolean finite(double[] v) {
		return v != null && v.length >= 3 && Double.isFinite(v[0]) && Double.isFinite(v[1]) && Double.isFinite(v[2]);
	}
}
