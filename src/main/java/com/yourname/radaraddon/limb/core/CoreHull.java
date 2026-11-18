package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a (PL-026): the hull controller. Every physics step, from the body as it is now (no tick-old pose - the R1 root
 * cause of the 18 m/s ceiling), it works out the force and torque that bring the centre of mass to its height, the
 * body's up to its target, the velocity and yaw rate to theirs (springs and dampers: virtual model control), and puts
 * that on the feet on the ground ({@link CoreForces}). A foot pushes only while planted and its hip still reaches it.
 * Jump (U3, one press = a full jump): PUSH drives up at {@link #JUMP_PEAK} times the weight until the take-off speed,
 * then nothing (ballistic); AIR nothing; feet READY in the air plant themselves where they touch their ground; LAND
 * brakes the fall within the stroke the legs have left, at most {@link #JUMP_PEAK}. One per walker (physics thread).
 * Pure. Top-level class.
 */
public final class CoreHull {
	public static final double G = 9.81;
	/** Height: natural frequency (rad/s), damping ratio. Attitude: the same. */
	public static final double H_W = 5.0, H_Z = 1.0, A_W = 6.0, A_Z = 1.0;
	/** Velocity gain (1/s) and the most a velocity correction asks (m/s²); yaw-rate gain (1/s). */
	public static final double V_K = 2.5, V_ACC = 6.0, YAW_K = 4.0;
	/** A foot's most normal force, times its share of the weight: walking, and pushing / landing a jump. */
	public static final double PEAK = 3.0, JUMP_PEAK = 6.0;
	/** A planted foot further than its reach plus this from its hip pushes nothing (blocks). */
	public static final double REACH_SLACK = 0.1;

	private boolean launched;
	private final boolean[] landed;
	private final double[][] landAnchor;
	/** Last step's totals and per-foot forces (logs, tests). */
	public final double[] lastF = new double[3], lastTau = new double[3];
	public final double[][] lastFeet;
	public int lastUsed;

	public CoreHull(int feet) {
		landed = new boolean[feet];
		landAnchor = new double[feet][];
		lastFeet = new double[feet][3];
	}

	/** Physics-thread contact of a READY foot (null: none yet) - the planner takes it over as planted. */
	public double[] landedAt(int i) {
		return landed[i] ? landAnchor[i].clone() : null;
	}

	public boolean launched() {
		return launched;
	}

	/**
	 * One physics step: each foot's force (world) into {@code out[i]} (zero for a foot that gives none); returns how many
	 * feet push.
	 */
	public int step(CoreState s, CoreTargets t, double[][] out) {
		int n = t.foot.length;
		for (double[] o : out) {
			o[0] = o[1] = o[2] = 0.0;
		}
		if (t.mode != CoreTargets.PUSH && t.mode != CoreTargets.AIR) {
			launched = false;
		}
		for (int i = 0; i < n; i++) {
			if (t.foot[i] != CoreTargets.FOOT_READY) {
				landed[i] = false;   // a foot keeps the place it first touched while it is READY
			}
		}
		double m = s.mass, mg = m * G;
		// feet that push this step
		int[] idx = new int[n];
		double[][] r = new double[n][];
		int k = 0;
		for (int i = 0; i < n; i++) {
			double[] at = null;
			if (t.foot[i] == CoreTargets.FOOT_PLANTED) {
				at = t.anchor[i];
			} else if (t.foot[i] == CoreTargets.FOOT_READY) {
				if (!landed[i]) {
					double[] fw = s.toWorld(t.readyB[i]);
					if (Double.isFinite(t.ground[i]) && fw[1] - LimbFootR() <= t.ground[i] + t.readyTol[i]) {
						landed[i] = true;
						landAnchor[i] = new double[] {fw[0], t.ground[i] + LimbFootR(), fw[2]};
					}
				}
				at = landed[i] ? landAnchor[i] : null;
			}
			if (at == null) {
				continue;
			}
			double[] hw = s.toWorld(t.hipB[i]);
			double d = Math.sqrt(sq(hw[0] - at[0]) + sq(hw[1] - at[1]) + sq(hw[2] - at[2]));
			if (d > t.reach[i] + REACH_SLACK) {
				continue;   // the leg cannot reach it: it holds nothing
			}
			idx[k] = i;
			r[k] = new double[] {at[0] - s.p[0], at[1] - s.p[1], at[2] - s.p[2]};
			k++;
		}
		lastUsed = k;
		if (k == 0 || t.mode == CoreTargets.AIR || t.mode == CoreTargets.PUSH && launched) {
			clearLast();
			return 0;
		}
		// vertical
		double ay;
		if (t.mode == CoreTargets.PUSH) {
			if (s.v[1] >= t.vTakeoff) {
				launched = true;
				clearLast();
				return 0;
			}
			ay = (JUMP_PEAK - 1.0) * G;
		} else {
			ay = H_W * H_W * (t.yRef - s.p[1]) - 2.0 * H_Z * H_W * s.v[1];
			if (t.mode == CoreTargets.LAND && s.v[1] < 0.0) {
				double room = Math.max(0.25, s.p[1] - t.yLandMin);
				ay = Math.max(ay, 1.15 * s.v[1] * s.v[1] / (2.0 * room));
			}
			double top = (t.mode == CoreTargets.LAND ? JUMP_PEAK : PEAK) - 1.0;
			ay = Math.max(-0.9 * G, Math.min(top * G, ay));
		}
		// horizontal
		double ax = V_K * (t.vT[0] - s.v[0]), az = V_K * (t.vT[2] - s.v[2]);
		double ah = Math.hypot(ax, az);
		if (ah > V_ACC) {
			ax *= V_ACC / ah;
			az *= V_ACC / ah;
		}
		double[] F = {m * ax, m * (G + ay), m * az};
		// attitude: the up toward its target, the tilt rate damped, the yaw rate to its target
		double[] u = s.up(), ut = t.upT;
		double[] e = {u[1] * ut[2] - u[2] * ut[1], u[2] * ut[0] - u[0] * ut[2], u[0] * ut[1] - u[1] * ut[0]};
		double wu = s.w[0] * u[0] + s.w[1] * u[1] + s.w[2] * u[2];
		double[] wt = {s.w[0] - wu * u[0], s.w[1] - wu * u[1], s.w[2] - wu * u[2]};
		double kp = A_W * A_W, kd = 2.0 * A_Z * A_W, yaw = YAW_K * (t.wyT - wu);
		double[] alpha = {kp * e[0] - kd * wt[0] + yaw * u[0], kp * e[1] - kd * wt[1] + yaw * u[1], kp * e[2] - kd * wt[2] + yaw * u[2]};
		double[] tau = CoreState.mul(s.inertia, alpha);
		double peak = t.mode == CoreTargets.PUSH || t.mode == CoreTargets.LAND ? JUMP_PEAK : PEAK;
		double[] nMax = new double[k];
		double lever = 0.0;
		for (int j = 0; j < k; j++) {
			nMax[j] = peak * mg / k * (k > 1 ? 1.5 : 1.0);
			lever = Math.max(lever, Math.hypot(r[j][0], r[j][2]));
		}
		double[][] f = new double[k][3];
		CoreForces.split(k, r, F, tau, nMax, CoreForces.MU, mg, Math.max(1.0, lever), f);
		clearLast();
		for (int j = 0; j < k; j++) {
			int i = idx[j];
			out[i][0] = f[j][0];
			out[i][1] = f[j][1];
			out[i][2] = f[j][2];
			lastFeet[i][0] = f[j][0];
			lastFeet[i][1] = f[j][1];
			lastFeet[i][2] = f[j][2];
			lastF[0] += f[j][0];
			lastF[1] += f[j][1];
			lastF[2] += f[j][2];
			lastTau[0] += r[j][1] * f[j][2] - r[j][2] * f[j][1];
			lastTau[1] += r[j][2] * f[j][0] - r[j][0] * f[j][2];
			lastTau[2] += r[j][0] * f[j][1] - r[j][1] * f[j][0];
		}
		return k;
	}

	private void clearLast() {
		for (int c = 0; c < 3; c++) {
			lastF[c] = 0.0;
			lastTau[c] = 0.0;
		}
		for (double[] f : lastFeet) {
			f[0] = f[1] = f[2] = 0.0;
		}
	}

	private static double LimbFootR() {
		return com.yourname.radaraddon.limb.LimbLeg.RADIUS;
	}

	static double sq(double v) {
		return v * v;
	}
}
