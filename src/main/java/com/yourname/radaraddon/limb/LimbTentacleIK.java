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
 * LIMB-14c (user 11-19 「这穿墙是无法解决了吗」): with the segments' sample points and a {@link LimbTentacleSolid}, each step
 * also pushes every point found inside a solid block out through the block's nearest open face (up to {@link #AVOID_ROWS}
 * of the deepest, weighted {@link #W_AVOID} over the grip point): the arm bends round the ground, walls and its own hull on
 * its way instead of being driven through them and held back after (LimbTentacleClearance still holds any new entry).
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
		double mount = LimbKinematics.mountYaw(hinges);
		double[] q = mount == 0 ? CraneRigMath.IDENTITY.clone() : CraneRigMath.axisAngle(0, 1, 0, -mount);
		double[] at = null, prev = null;
		for (int j = 0; j < hinges.length; j++) {
			double[] p = LimbKinematics.pivot(facing2d, hinges[j]);
			if (j == 0) {
				at = LimbKinematics.mountedPoint(p.clone(), mount);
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

	/** LIMB-14c: points inside blocks pushed out a step (most), their weight over the grip point's, how far out each step aims past the face, the most a step. */
	public static final int AVOID_ROWS = 8;
	/**
	 * LIMB-14c: steps of a call made from where the joints are while the arm is held back by a block - the asked pose stays
	 * near the real one, so the way out is found from there (real client Q: seeded with its own last answer, the IK had
	 * "reached" a husk 23 blocks away while the real joints lay on the grass, every one put back each tick).
	 */
	public static final int ROUNDS_NEAR = 3;
	/** LIMB-14c: rounds after the solve with only the points still in blocks pushed out. */
	public static final int CLEAN_ROUNDS = 2;
	public static final double W_AVOID = 2.0, AVOID_GAP = 0.05, AVOID_STEP = 0.6;

	/** A warm solve this far off (blocks) is tried again from the straight limb; that is kept when better by RESTART_GAIN. */
	public static final double RESTART_ERR = 1.0, RESTART_GAIN = 0.5;

	/**
	 * One tick's solve (LimbTentacle): {@link #solve} from the joints as they are; when that stays more than
	 * {@link #RESTART_ERR} off, once more from the straight limb, kept when nearer by {@link #RESTART_GAIN} (real client 11-18:
	 * from a folded pose the warm start sat in a local minimum 6.93 short of a nearly straight reach, tick after tick). In place.
	 */
	public static double solveTick(int facing2d, int[][] hinges, double[] gripRest, double[] values, double[] target, double[] approach) {
		return solveTick(facing2d, hinges, gripRest, values, target, approach, null, null);
	}

	/** LIMB-14c: {@link #solveTick} steering part k's rest-frame points {@code cells[k]} out of {@code solid} (either null: none). */
	public static double solveTick(int facing2d, int[][] hinges, double[] gripRest, double[] values, double[] target, double[] approach, double[][][] cells,
			LimbTentacleSolid solid) {
		double r = solve(facing2d, hinges, gripRest, values, target, approach, cells, solid, ROUNDS);
		if (!(r > RESTART_ERR)) {
			return r;
		}
		double[] fresh = new double[values.length];
		double rf = solve(facing2d, hinges, gripRest, fresh, target, approach, cells, solid, ROUNDS);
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
		return solve(facing2d, hinges, gripRest, values, target, approach, null, null, ROUNDS);
	}

	/**
	 * LIMB-14c: the held arm's call - {@link #ROUNDS_NEAR} steps from {@code values} (the joints as they are), no restart from
	 * the straight limb.
	 */
	public static double solveNear(int facing2d, int[][] hinges, double[] gripRest, double[] values, double[] target, double[] approach, double[][][] cells,
			LimbTentacleSolid solid) {
		return solve(facing2d, hinges, gripRest, values, target, approach, cells, solid, ROUNDS_NEAR);
	}

	/**
	 * LIMB-14c: {@link #solve} with part k's sample points {@code cells[k]} (rest frame, relative to the base block's corner;
	 * null or empty: none) steered out of {@code solid} (null: nothing solid).
	 */
	public static double solve(int facing2d, int[][] hinges, double[] gripRest, double[] values, double[] target, double[] approach, double[][][] cells,
			LimbTentacleSolid solid, int rounds) {
		return solve(facing2d, hinges, gripRest, values, target, approach, cells, solid, rounds, null);
	}

	/**
	 * LIMB-IK2 P0-A: {@link #solve} with second-order goals ({@code posture}, or null: exactly the solve above) - each step
	 * adds the posture's move projected into the main task's damped null space, (I - J⁺J) z with J⁺ = Jᵀ(JJᵀ + λ²I)⁻¹.
	 */
	public static double solve(int facing2d, int[][] hinges, double[] gripRest, double[] values, double[] target, double[] approach, double[][][] cells,
			LimbTentacleSolid solid, int rounds, LimbIkPosture posture) {
        return solveFree(facing2d,hinges,gripRest,values,target,approach,cells,solid,rounds,posture,0);
    }

    /** A keyed mounting shaft is part of the forward transform but cannot contribute
     * virtual motion to the Jacobian. All ordinary arms solve from joint zero. */
    static double solveFree(int facing2d,int[][] hinges,double[] gripRest,double[] values,double[] target,
            double[] approach,double[][][] cells,LimbTentacleSolid solid,int rounds,LimbIkPosture posture,int first) {
		int n = hinges.length;
		if (n == 0 || values.length < 2 * n || !finite(target)) {
			return Double.POSITIVE_INFINITY;
		}
		int m0 = approach != null ? 6 : 3;
		boolean avoid = solid != null && cells != null;
		double[][] w = new double[n][], up = new double[n][], right = new double[n][], post = avoid ? new double[n][] : null;
		double[][] restPivot = new double[n][];
		for (int j = 0; j < n; j++) {
			restPivot[j] = LimbKinematics.pivot(facing2d, hinges[j]);
		}
		double[] e = new double[m0 + AVOID_ROWS + LimbIkPosture.SPACE_ROWS];
		double[][] spaceRows = new double[LimbIkPosture.SPACE_ROWS][];
		double[][] hit = new double[AVOID_ROWS][];
		// LIMB-14c: after the rounds, up to CLEAN_ROUNDS more with the points still in blocks only (no pull to the target): the
		// pose asked is out of the blocks where it can be (real client Q: the arm the lifted hull hung by kept a joint 0.12 in
		// the grass - the pull to the claw's hold and the push out stood even)
		for (int r = 0; r < rounds + (avoid ? CLEAN_ROUNDS : 0); r++) {
			boolean clean = r >= rounds;
			double[] tip = axes(facing2d, hinges, values, gripRest, w, up, right, post);
			// LIMB-14c: the deepest sample points inside solid blocks now - {part, x, y, z, nx, ny, nz, depth}
			int nh = avoid ? inside(cells, solid, w, post, restPivot, n, hit) : 0;
			if (clean && nh == 0) {
				break;
			}
			int mt = clean ? 0 : m0;
			// LIMB-IK2 P1-A: the arm off itself and off other arms (ik2 only: with a posture)
			int nsp = posture == null || clean ? 0 : posture.space(hinges, w, spaceRows);
			int m = mt + nh + nsp;
			double[][] jac = new double[m][2 * n];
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
			if (m0 == 6) {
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
			// LIMB-IK2: the last FINISH rounds of a call without the posture - the main task settles each tick
			double[] z = posture == null || clean || r >= rounds - LimbIkPosture.FINISH ? null : posture.want(hinges, values, w, up, right);
			if (el < 1.0e-3 && eo < 1.0e-3 && nh == 0 && nsp == 0 && (z == null || maxAbs(z) < 1.0e-4)) {
				break;
			}
			for (int j = first; j < n && !clean; j++) {
				double[] rp = {tip[0] - w[j][0], tip[1] - w[j][1], tip[2] - w[j][2]};
				// pitch: +d turns the subtree about right; yaw: +d turns it about -up (Q = pre · R(up, -yaw) · R(right, pitch))
				column(jac, 2 * j, right[j], rp, m0);
				column(jac, 2 * j + 1, new double[] {-up[j][0], -up[j][1], -up[j][2]}, rp, m0);
			}
			for (int i = 0; i < nh; i++) {
				// a point of part k moves with hinges 0..k only: along its way out, weighted
				double[] h = hit[i];
				int k = (int) h[0];
				for (int j = 0; j <= k && j < n; j++) {
					double[] rp = {h[1] - w[j][0], h[2] - w[j][1], h[3] - w[j][2]};
					jac[mt + i][2 * j] = W_AVOID * dot(h, 4, cross(right[j], rp));
					jac[mt + i][2 * j + 1] = W_AVOID * dot(h, 4, cross(new double[] {-up[j][0], -up[j][1], -up[j][2]}, rp));
				}
				e[mt + i] = W_AVOID * Math.min(AVOID_STEP, h[7] + AVOID_GAP);
			}
			for (int i = 0; i < nsp; i++) {
				// a sample point that hinges from..to move: along its way out, weighted
				double[] h = spaceRows[i];
				int row = mt + nh + i;
				for (int j = (int) h[0]; j <= (int) h[1] && j < n; j++) {
					double[] rp = {h[2] - w[j][0], h[3] - w[j][1], h[4] - w[j][2]};
					jac[row][2 * j] = W_AVOID * dot(h, 5, cross(right[j], rp));
					jac[row][2 * j + 1] = W_AVOID * dot(h, 5, cross(new double[] {-up[j][0], -up[j][1], -up[j][2]}, rp));
				}
				e[row] = W_AVOID * Math.min(AVOID_STEP, h[8] + AVOID_GAP);
			}
			if (first>0) for (int i=mt;i<m;i++) java.util.Arrays.fill(jac[i],0,2*first,0);
            double[] y = dampedSolve(jac, e, m, 2 * n, DAMP);
			if (y == null) {
				break;
			}
			// LIMB-IK2 P0-A: the posture's move in the main task's null space (z - J⁺ J z)
			double[] ns = null;
			if (z != null) {
				double[] jz = new double[m];
				for (int i = 0; i < m; i++) {
					double sum = 0.0;
					for (int c = 0; c < 2 * n; c++) {
						sum += jac[i][c] * z[c];
					}
					jz[i] = sum;
				}
				double[] y2 = m == 0 ? new double[0] : dampedSolve(jac, jz, m, 2 * n, DAMP);
				if (y2 != null) {
					ns = z;
					for (int k = 0; k < 2 * n; k++) {
						double sum = 0.0;
						for (int i = 0; i < m; i++) {
							sum += jac[i][k] * y2[i];
						}
						ns[k] -= sum;
					}
				}
			}
			for (int k = 2*first; k < 2 * n; k++) {
				double dk = ns == null ? 0.0 : ns[k];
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

	/**
	 * {@link #forward} plus each hinge's pivot, frame up (before its yaw) and right (after its yaw), all in the limb's frame;
	 * {@code post} (or null): each hinge's frame after its turn (its part's turn).
	 */
	static double[] axes(int facing2d, int[][] hinges, double[] values, double[] gripRest, double[][] w, double[][] up, double[][] right, double[][] post) {
		double[][] pre = new double[hinges.length][];
		double[] tip = forward(facing2d, hinges, values, gripRest, w, pre);
		double[] s = LimbKinematics.right(facing2d);
		for (int j = 0; j < hinges.length; j++) {
			up[j] = CraneRigMath.rotate(pre[j], 0.0, 1.0, 0.0);
			double[] qy = CraneRigMath.mul(pre[j], CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yaw(values, j, hinges[j])));
			right[j] = CraneRigMath.rotate(qy, s[0], s[1], s[2]);
			if (post != null) {
				post[j] = CraneRigMath.normalize(CraneRigMath.mul(qy, CraneRigMath.axisAngle(s[0], s[1], s[2], pitch(values, j, hinges[j]))));
			}
		}
		return tip;
	}

	/** LIMB-14c: where rest-frame point {@code r} of part {@code k} is now (its hinge's pivot {@code w}, turn {@code post}). */
	public static double[] partPoint(double[] w, double[] post, double[] restPivot, double[] r) {
		double[] d = CraneRigMath.rotate(post, r[0] - restPivot[0], r[1] - restPivot[1], r[2] - restPivot[2]);
		return new double[] {w[0] + d[0], w[1] + d[1], w[2] + d[2]};
	}

	/**
	 * LIMB-14c: the sample points inside solid blocks now, the deepest {@code hit.length} of them into {@code hit} as {part,
	 * x, y, z, nx, ny, nz, depth}; returns how many.
	 */
	private static int inside(double[][][] cells, LimbTentacleSolid solid, double[][] w, double[][] post, double[][] restPivot, int n, double[][] hit) {
		int c = 0;
		for (int k = 0; k < n && k < cells.length; k++) {
			if (cells[k] == null) {
				continue;
			}
			for (double[] r : cells[k]) {
				double[] p = partPoint(w[k], post[k], restPivot[k], r);
				double[] o = solid.out(p[0], p[1], p[2]);
				if (o == null || !(o[3] > 0.0)) {
					continue;
				}
				double[] h = {k, p[0], p[1], p[2], o[0], o[1], o[2], o[3]};
				if (c < hit.length) {
					hit[c++] = h;
					continue;
				}
				int least = 0;
				for (int i = 1; i < c; i++) {
					if (hit[i][7] < hit[least][7]) {
						least = i;
					}
				}
				if (h[7] > hit[least][7]) {
					hit[least] = h;
				}
			}
		}
		return c;
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	/** {@code h[from..from+2]} · {@code v}. */
	private static double dot(double[] h, int from, double[] v) {
		return h[from] * v[0] + h[from + 1] * v[1] + h[from + 2] * v[2];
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

	private static double maxAbs(double[] v) {
		double m = 0.0;
		for (double x : v) {
			m = Math.max(m, Math.abs(x));
		}
		return m;
	}

	private static double sq(double x) {
		return x * x;
	}

	private static boolean finite(double[] v) {
		return v != null && v.length >= 3 && Double.isFinite(v[0]) && Double.isFinite(v[1]) && Double.isFinite(v[2]);
	}
}
