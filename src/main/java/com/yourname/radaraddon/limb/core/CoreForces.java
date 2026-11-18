package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a: splits the force and torque the hull controller wants (about the centre of mass, world) over the feet on
 * the ground, as each foot can give it: pushing only (normal ≥ 0), at most its share of the load, sideways within its
 * friction (μ times its normal). Weighted least squares on the six totals (vertical force and roll / pitch torque weigh
 * most), a little of each foot's own force (so a redundant stance shares its load), solved by projected block
 * Gauss-Seidel - fixed sweeps, n ≤ a few feet. A wrench the feet cannot give (the mass outside their support) is given
 * as far as they can: no foot pulls, none slides past its friction - the body then tips as it would. LIMB-9 (U12, every
 * foot grips; U14, within a limit): each foot has its own contact normal and grip - its force along the normal from
 * minus its grip (pulling) to its most, across within μ (normal + grip): the grip presses the foot on as a load would
 * (magnetic / suction climbing robots). Pure. Top-level.
 */
public final class CoreForces {
	/** Friction coefficient (LimbFootContact's). */
	public static final double MU = 0.9;
	/** Sweeps. */
	public static final int SWEEPS = 40;
	/** Weights of the totals {Fx, Fy, Fz, τx, τy, τz} (forces in units of the weight, torques of the weight × lever). */
	static final double[] W = {1.0, 4.0, 1.0, 4.0, 1.0, 4.0};
	/** Each foot's own force, against the totals (spreads the load). */
	static final double LAMBDA = 1.0e-3;

	private CoreForces() {}

	/**
	 * Feet {@code r[i]} (from the centre of mass, world, i < n), wanted force {@code F} and torque {@code tau}: each foot's
	 * force (world) into {@code f[i]}. {@code nMax[i]}: its most normal force; {@code weight}: the body's weight (scales
	 * the forces), {@code lever} the torques (blocks).
	 */
	public static void split(int n, double[][] r, double[] F, double[] tau, double[] nMax, double mu, double weight, double lever, double[][] f) {
		split(n, r, F, tau, nMax, null, null, mu, weight, lever, f);
	}

	/** As above, foot {@code i} on a surface of unit normal {@code nrm[i]} (null: world up) gripping up to {@code grip[i]} (null: none). */
	public static void split(int n, double[][] r, double[] F, double[] tau, double[] nMax, double[][] nrm, double[] grip, double mu, double weight,
			double lever, double[][] f) {
		split(n, r, F, tau, nMax, nrm, grip, mu, weight, lever, W, f);
	}

	/**
	 * LIMB-9: on a wall / ceiling, solved in the surface's frame (its normal as y), every force and torque weighed as the
	 * weight - the ground's weights, whose least weighed torque is about world up, would leave a hull on a wall free to roll.
	 */
	public static void splitOn(int n, double[][] r, double[] F, double[] tau, double[] nMax, double[][] nrm, double[] grip, double mu,
			double weight, double lever, double[] up, double[][] f) {
		double[] ey = up.clone(), ex = Math.abs(up[1]) < 0.9 ? new double[] {0.0, 1.0, 0.0} : new double[] {1.0, 0.0, 0.0};
		double d = ex[0] * ey[0] + ex[1] * ey[1] + ex[2] * ey[2];
		for (int k = 0; k < 3; k++) {
			ex[k] -= d * ey[k];
		}
		double el = Math.sqrt(ex[0] * ex[0] + ex[1] * ex[1] + ex[2] * ex[2]);
		for (int k = 0; k < 3; k++) {
			ex[k] /= el;
		}
		double[] ez = {ex[1] * ey[2] - ex[2] * ey[1], ex[2] * ey[0] - ex[0] * ey[2], ex[0] * ey[1] - ex[1] * ey[0]};
		double[][] rl = new double[n][], nl = new double[n][], fl = new double[n][3];
		for (int i = 0; i < n; i++) {
			rl[i] = toFrame(r[i], ex, ey, ez);
			nl[i] = toFrame(nrm[i], ex, ey, ez);
		}
		split(n, rl, toFrame(F, ex, ey, ez), toFrame(tau, ex, ey, ez), nMax, nl, grip, mu, weight, lever, W_ON, fl);
		for (int i = 0; i < n; i++) {
			for (int k = 0; k < 3; k++) {
				f[i][k] = fl[i][0] * ex[k] + fl[i][1] * ey[k] + fl[i][2] * ez[k];
			}
		}
	}

	/**
	 * LIMB-9: the weights on a surface (its frame): all as the weight - on a wall the turn about its normal works against
	 * gravity too (the hull swings round under its feet like a pendulum: it drifted 8 blocks sideways up a 20-block wall).
	 */
	static final double[] W_ON = {4.0, 4.0, 4.0, 4.0, 4.0, 4.0};

	private static double[] toFrame(double[] v, double[] ex, double[] ey, double[] ez) {
		return new double[] {v[0] * ex[0] + v[1] * ex[1] + v[2] * ex[2], v[0] * ey[0] + v[1] * ey[1] + v[2] * ey[2], v[0] * ez[0] + v[1] * ez[1] + v[2] * ez[2]};
	}

	private static void split(int n, double[][] r, double[] F, double[] tau, double[] nMax, double[][] nrm, double[] grip, double mu, double weight,
			double lever, double[] wts, double[][] f) {
		if (n <= 0) {
			return;
		}
		double sf = 1.0 / Math.max(1.0e-9, weight), st = sf / Math.max(1.0e-9, lever);
		double[] c = new double[6];
		for (int k = 0; k < 6; k++) {
			double s = k < 3 ? sf : st;
			c[k] = wts[k] * s * s;
		}
		double[] b = {F[0], F[1], F[2], tau[0], tau[1], tau[2]};
		// A_i (6 x 3): identity on the forces, skew(r_i) on the torques
		double[][][] a = new double[n][6][3];
		for (int i = 0; i < n; i++) {
			double rx = r[i][0], ry = r[i][1], rz = r[i][2];
			a[i][0][0] = 1;
			a[i][1][1] = 1;
			a[i][2][2] = 1;
			a[i][3][1] = -rz;
			a[i][3][2] = ry;
			a[i][4][0] = rz;
			a[i][4][2] = -rx;
			a[i][5][0] = -ry;
			a[i][5][1] = rx;
		}
		double lam = LAMBDA * c[1];
		double[][][] h = new double[n][n][9];
		double[][] g = new double[n][3];
		for (int i = 0; i < n; i++) {
			for (int u = 0; u < 3; u++) {
				double s = 0;
				for (int k = 0; k < 6; k++) {
					s += c[k] * a[i][k][u] * b[k];
				}
				g[i][u] = s;
			}
			for (int j = 0; j < n; j++) {
				for (int u = 0; u < 3; u++) {
					for (int v = 0; v < 3; v++) {
						double s = 0;
						for (int k = 0; k < 6; k++) {
							s += c[k] * a[i][k][u] * a[j][k][v];
						}
						h[i][j][u * 3 + v] = s + (i == j && u == v ? lam : 0.0);
					}
				}
			}
		}
		double[][] inv = new double[n][];
		for (int i = 0; i < n; i++) {
			inv[i] = invert(h[i][i]);
			double share = Math.max(0.0, Math.min(nMax[i], F[1] / n));
			f[i][0] = 0.0;
			f[i][1] = share;
			f[i][2] = 0.0;
		}
		double[] rhs = new double[3];
		for (int sweep = 0; sweep < SWEEPS; sweep++) {
			for (int i = 0; i < n; i++) {
				rhs[0] = g[i][0];
				rhs[1] = g[i][1];
				rhs[2] = g[i][2];
				for (int j = 0; j < n; j++) {
					if (j == i) {
						continue;
					}
					double[] m = h[i][j];
					rhs[0] -= m[0] * f[j][0] + m[1] * f[j][1] + m[2] * f[j][2];
					rhs[1] -= m[3] * f[j][0] + m[4] * f[j][1] + m[5] * f[j][2];
					rhs[2] -= m[6] * f[j][0] + m[7] * f[j][1] + m[8] * f[j][2];
				}
				double[] m = inv[i];
				double x = m[0] * rhs[0] + m[1] * rhs[1] + m[2] * rhs[2];
				double y = m[3] * rhs[0] + m[4] * rhs[1] + m[5] * rhs[2];
				double z = m[6] * rhs[0] + m[7] * rhs[1] + m[8] * rhs[2];
				if (nrm == null && grip == null) {
					project(x, y, z, nMax[i], mu, f[i]);
				} else {
					project(x, y, z, nrm == null ? UP : nrm[i], grip == null ? 0.0 : grip[i], nMax[i], mu, f[i]);
				}
			}
		}
	}

	/** (x, y, z) into the foot's cone: 0 ≤ y ≤ nMax, |(x, z)| ≤ μ y. */
	static void project(double x, double y, double z, double nMax, double mu, double[] out) {
		double ny = Math.max(0.0, Math.min(nMax, Double.isFinite(y) ? y : 0.0));
		double t = Math.hypot(x, z), lim = mu * ny;
		double s = t > lim && t > 0.0 ? lim / t : 1.0;
		out[0] = Double.isFinite(x) ? x * s : 0.0;
		out[1] = ny;
		out[2] = Double.isFinite(z) ? z * s : 0.0;
	}

	static final double[] UP = {0.0, 1.0, 0.0};

	/** (x, y, z) into the gripping foot's cone on a surface of normal {@code n}: −grip ≤ normal ≤ nMax, across ≤ μ (normal + grip). */
	static void project(double x, double y, double z, double[] n, double grip, double nMax, double mu, double[] out) {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
			x = y = z = 0.0;
		}
		double fn = x * n[0] + y * n[1] + z * n[2];
		double tx = x - fn * n[0], ty = y - fn * n[1], tz = z - fn * n[2];
		fn = Math.max(-grip, Math.min(nMax, fn));
		double t = Math.sqrt(tx * tx + ty * ty + tz * tz), lim = mu * (fn + grip);
		double s = t > lim && t > 0.0 ? Math.max(0.0, lim) / t : 1.0;
		out[0] = fn * n[0] + tx * s;
		out[1] = fn * n[1] + ty * s;
		out[2] = fn * n[2] + tz * s;
	}

	/** Inverse of a 3 x 3 (row-major); a singular one: zero. */
	static double[] invert(double[] m) {
		double a = m[0], b = m[1], c = m[2], d = m[3], e = m[4], f = m[5], g = m[6], h = m[7], i = m[8];
		double A = e * i - f * h, B = -(d * i - f * g), C = d * h - e * g;
		double det = a * A + b * B + c * C;
		if (!(Math.abs(det) > 1.0e-300)) {
			return new double[9];
		}
		double k = 1.0 / det;
		return new double[] {A * k, -(b * i - c * h) * k, (b * f - c * e) * k, B * k, (a * i - c * g) * k, -(a * f - c * d) * k, C * k,
				-(a * h - b * g) * k, (a * e - b * d) * k};
	}
}
