package com.yourname.radaraddon.limb;

/**
 * LIMB-IK2 P0-A (plan 2026-11-23 §3 P0-A): the second-order goals of a tentacle's IK step - taken only in the main task's
 * (damped) null space, so the grip point's place, the claw's pointing and the push out of blocks come first: the joints
 * near a comfortable pose ({@link #comfort}, the station's stand-by pose: the unused length held up and curled by the base
 * instead of thrown out in one wide arc), neighbouring joints bending alike ({@link #W_SMOOTH}: no kink), and little change
 * from where the call started ({@link #W_CHANGE}: no needless swing). A joint at or near a limit takes no secondary move
 * into it. Degrees. Pure; top-level class.
 */
public final class LimbIkPosture {
	/** Weights of the three goals (per degree of the term's own gradient). */
	public static final double W_COMFORT = d("comfort", 0.10), W_SMOOTH = d("smooth", 0.06), W_CHANGE = d("change", 0.04);
	/** Weight of the joints' distance off the line from the first pivot to the target (per block², radians a step). */
	public static final double W_LINE = d("line", 0.05);

	private static double d(String k, double def) {
		String v = System.getProperty("limb.ik2." + k);
		return v == null ? def : Double.parseDouble(v);
	}
	/** The zone goal instead of the line goal, and its margins (blocks): past the target, behind the base, below, sideways. */
	public static final boolean ZONE = d("zone", 1) > 0.5;
	public static final double ZONE_AHEAD = d("zahead", 1.5), ZONE_BEHIND = d("zbehind", 0.5), ZONE_BELOW = d("zbelow", 1.0), ZONE_SIDE = d("zside", 2.0);
	/** The last rounds of a call taken without the posture (the grip point settles on the target). */
	public static final int FINISH = (int) d("finish", 4);
	/** The most a joint moves a step for the secondary goals alone (degrees). */
	public static final double STEP_MAX = d("step", 0.5);
	/** Within this of a limit (degrees) a secondary move into it is scaled down to nothing. */
	public static final double LIMIT_SOFT = 8.0;

	/** The comfortable pose (pitch, yaw per hinge; degrees). */
	public final double[] comfort;
	/** The joints when the call started (degrees). */
	final double[] start;
	/** The line goal at full weight for a target within NEAR_FULL of the arm's length, none past NEAR_NONE. */
	public static final double NEAR_FULL = d("nearfull", 0.3), NEAR_NONE = d("nearnone", 0.6);
	/** The line goal's share now (0..1, by how near the target is). */
	double lineShare = 1.0;
	/** How much of the posture move is taken (1 full .. 0 none; LimbTentacleIK2 fades it once the target holds still). */
	double scale = 1.0;
	/** The line the arm keeps near: the first pivot, the target (limb frame; null: no such goal). */
	double[] lineFrom, lineTo;

	public LimbIkPosture(double[] comfort, double[] start) {
		this.comfort = comfort;
		this.start = start;
	}

	/** The posture's move scaled by {@code k} (0..1). */
	public LimbIkPosture scaled(double k) {
		scale = Math.max(0.0, Math.min(1.0, k));
		return this;
	}

	/** With the goal of the pivots near the line from {@code from} (the first pivot) to {@code to} (the target). */
	public LimbIkPosture line(double[] from, double[] to) {
		lineFrom = from;
		lineTo = to;
		return this;
	}

	/**
	 * LIMB-IK2 container run: the line goal fades with the target's distance against the arm's {@code length} (blocks) -
	 * near (a long arm for something close) it keeps the arm from arching wide; farther the arm has no slack to arch with
	 * and the goal only swung the whole arm round each time the target moved.
	 */
	public LimbIkPosture near(double length) {
		if (lineFrom != null && lineTo != null && length > 0.0) {
			double d = Math.sqrt((lineTo[0] - lineFrom[0]) * (lineTo[0] - lineFrom[0]) + (lineTo[1] - lineFrom[1]) * (lineTo[1] - lineFrom[1])
					+ (lineTo[2] - lineFrom[2]) * (lineTo[2] - lineFrom[2])) / length;
			lineShare = Math.max(0.0, Math.min(1.0, (NEAR_NONE - d) / (NEAR_NONE - NEAR_FULL)));
		}
		return this;
	}

	/**
	 * The secondary move wanted now (radians per joint value; before the null-space projection): down the gradient of
	 * W_COMFORT (θ - comfort)² + W_SMOOTH Σ (θ_k - θ_k±1)² (pitch with pitch, yaw with yaw) + W_CHANGE (θ - start)², each
	 * at most {@link #STEP_MAX}, nothing into a limit within {@link #LIMIT_SOFT}.
	 */
	double[] want(int[][] hinges, double[] values, double[][] w, double[][] up, double[][] right) {
		int n2 = 2 * hinges.length;
		double[] z = new double[n2];
		double[] lg = lineGrad(hinges.length, w, up, right);
		for (int k = 0; k < n2; k++) {
			double th = values[k];
			double g = W_COMFORT * lineShare * (th - at(comfort, k)) + W_CHANGE * (th - at(start, k));
			double s = 0.0;
			if (k - 2 >= 0) {
				s += th - values[k - 2];
			}
			if (k + 2 < n2) {
				s += th - values[k + 2];
			}
			g += W_SMOOTH * s;
			double step = Math.max(-STEP_MAX, Math.min(STEP_MAX, -g - (lg == null ? 0.0 : Math.toDegrees(W_LINE * lineShare * lg[k]))));
			int[] h = hinges[k / 2];
			double lo = (k & 1) == 0 ? LimbKinematics.pitchMin(h) : -LimbKinematics.YAW_MAX;
			double hi = (k & 1) == 0 ? LimbKinematics.pitchMax(h) : LimbKinematics.YAW_MAX;
			double room = step > 0.0 ? hi - th : th - lo;
			if (room < LIMIT_SOFT) {
				step *= Math.max(0.0, room) / LIMIT_SOFT;
			}
			z[k] = Math.toRadians(step * scale);
		}
		return z;
	}

	/**
	 * d/dθ of ½ Σ_j |q_j|², q_j = pivot j's offset off the line (perpendicular; past the ends: to the end): a turn of joint
	 * value k about its axis a through pivot i moves pivot j > i by a × (w_j - w_i), so the gradient is Σ q_j · (a × (w_j - w_i)).
	 */
	private double[] lineGrad(int n, double[][] w, double[][] up, double[][] right) {
		if (W_LINE * lineShare <= 0.0 || lineFrom == null || lineTo == null || w == null) {
			return null;
		}
		double[] d = {lineTo[0] - lineFrom[0], lineTo[1] - lineFrom[1], lineTo[2] - lineFrom[2]};
		double dl = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		if (dl < 1.0e-6) {
			return null;
		}
		double[][] q = new double[n][];
		if (ZONE) {
			// LIMB-IK2 container/offline review: pulled onto the line the arm coiled round it - behind and under its own base,
			// crossing itself. Instead each pivot is kept inside a zone: not past the target (+ ZONE_AHEAD), not behind the
			// base, not below the lower of base and target (- ZONE_BELOW), within ZONE_SIDE of the line sideways - the spare
			// length goes up, into a tight arch over the target. q = the way back into the zone.
			double[] f = {d[0] / dl, 0.0, d[2] / dl};
			double fl = Math.sqrt(f[0] * f[0] + f[2] * f[2]);
			if (fl < 1.0e-6) {
				f = new double[] {1.0, 0.0, 0.0};
			} else {
				f[0] /= fl;
				f[2] /= fl;
			}
			double[] sd = {-f[2], 0.0, f[0]};
			double tf = d[0] * f[0] + d[2] * f[2], ts = d[0] * sd[0] + d[2] * sd[2];
			double low = Math.min(0.0, d[1]) - ZONE_BELOW;
			for (int j = 0; j < n; j++) {
				double rx = w[j][0] - lineFrom[0], ry = w[j][1] - lineFrom[1], rz = w[j][2] - lineFrom[2];
				double pf = rx * f[0] + rz * f[2], ps = rx * sd[0] + rz * sd[2];
				double ef = pf > tf + ZONE_AHEAD ? pf - tf - ZONE_AHEAD : pf < -ZONE_BEHIND ? pf + ZONE_BEHIND : 0.0;
				double es = ps > Math.max(0.0, ts) + ZONE_SIDE ? ps - Math.max(0.0, ts) - ZONE_SIDE : ps < Math.min(0.0, ts) - ZONE_SIDE ? ps - Math.min(0.0, ts) + ZONE_SIDE : 0.0;
				double eu = ry < low ? ry - low : 0.0;
				q[j] = new double[] {f[0] * ef + sd[0] * es, eu, f[2] * ef + sd[2] * es};
			}
		} else {
			for (int j = 0; j < n; j++) {
				double rx = w[j][0] - lineFrom[0], ry = w[j][1] - lineFrom[1], rz = w[j][2] - lineFrom[2];
				double t = Math.max(0.0, Math.min(dl, (rx * d[0] + ry * d[1] + rz * d[2]) / dl));
				q[j] = new double[] {rx - d[0] / dl * t, ry - d[1] / dl * t, rz - d[2] / dl * t};
			}
		}
		double[] g = new double[2 * n];
		for (int i = 0; i < n; i++) {
			for (int c = 0; c < 2; c++) {
				double ax = c == 0 ? right[i][0] : -up[i][0], ay = c == 0 ? right[i][1] : -up[i][1], az = c == 0 ? right[i][2] : -up[i][2];
				double sum = 0.0;
				for (int j = i + 1; j < n; j++) {
					double vx = w[j][0] - w[i][0], vy = w[j][1] - w[i][1], vz = w[j][2] - w[i][2];
					double mx = ay * vz - az * vy, my = az * vx - ax * vz, mz = ax * vy - ay * vx;
					sum += q[j][0] * mx + q[j][1] * my + q[j][2] * mz;
				}
				g[2 * i + c] = sum;
			}
		}
		return g;
	}

	private static double at(double[] a, int k) {
		return a != null && k < a.length && Double.isFinite(a[k]) ? a[k] : 0.0;
	}
}
