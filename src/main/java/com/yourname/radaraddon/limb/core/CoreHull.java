package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a (PL-026): the hull controller. Every physics step, from the body as it is now (no tick-old pose - the R1 root
 * cause of the 18 m/s ceiling), it works out the force and torque that bring the centre of mass to its height, the
 * body's up to its target, the velocity and yaw rate to theirs (springs and dampers: virtual model control), and puts
 * that on the feet on the ground ({@link CoreForces}). A foot pushes only while planted and its hip still reaches it.
 * Jump (U3, one press = a full jump): PUSH drives up at {@link #JUMP_PEAK} times the weight until the take-off speed,
 * then nothing (ballistic); AIR nothing; feet READY in the air plant themselves where they touch their ground; LAND
 * brakes the fall within the stroke the legs have left, at most {@link #JUMP_PEAK}. Steps keep the gait clock to the
 * physics step (CoreTargets#footAt): a foot stops pushing when its lift time passes and reaches for its ground when its
 * swing time is up, whatever tick the planner is on (MIT Cheetah: the contact schedule runs in the fast loop, footholds in
 * the slow one). One per walker (physics thread).
 * Pure. Top-level class.
 */
public final class CoreHull {
	public static final double G = 9.81;
	/** Height: natural frequency (rad/s), damping ratio. Attitude: the same. */
	public static final double H_W = 5.0, H_Z = 1.0, A_W = 6.0, A_Z = 1.0;
	/** Velocity gain (1/s) and the most a velocity correction asks (m/s²); yaw-rate gain (1/s). */
	public static final double V_K = 4.0, V_ACC = 8.0, YAW_K = 6.0;
	/** A foot's most normal force, times its share of the weight: walking, and pushing / landing a jump. */
	public static final double PEAK = 3.0, JUMP_PEAK = 6.0;
	/** A planted foot further than its reach plus this from its hip pushes nothing (blocks). */
	public static final double REACH_SLACK = 0.1;
	/** LIMB-9 (U12 / U14): each foot grips its surface up to this times its share of the weight (it may pull that hard). */
	public static final double GRIP = 2.5;
	/**
	 * LIMB-9 (U15, user 11-18 "都做"): in the air (a jump, a fall), landing from a fall, or tipped past 45° with no foot
	 * holding (on its back, its legs in the air), the hull is turned upright: its tilt rate driven (gain {@link #RIGHT_W}
	 * 1/s, at most {@link #RIGHT_ACC} rad/s²) to turn it at the rate the planner gives (fast in the air, a slow roll near the
	 * ground - a quick one about an edge on the ground pried the hull off it); walking it never is. A falling foot touches
	 * only once the hull is within {@link #RIGHT_LAND} degrees of upright (one side's feet braking a tipped hull threw it
	 * back over). Not physical (nothing pushes on it): the user allowed it, so a walker that falls off a ceiling lands on its
	 * feet and one that tips over gets up.
	 */
	public static final double RIGHT_W = 10.0, RIGHT_ACC = 40.0, RIGHT_LAND = 25.0, RIGHT_SLOW = 1.5;
	/** How far outside the pushing feet the zero-moment point may go (blocks: a foot's contact patch). */
	public static final double ZMP_PAD = 0.25;

	private boolean launched;
	// A short assisted stroke starts only on confirmed contact. Apply at COM so
	// pushing off a single planted foot does not roll the chassis.
	public double launchForce, glideX, glideZ;
	private double pushStart=Double.NaN, flightAge;
	private final boolean[] landed;
	private final double[][] landAnchor;
	/**
	 * LIMB-7b: what {@link #landedAt} / {@link #launched} read - the game runs this controller on the physics thread and the
	 * planner on the main thread (the offline bench runs both on one): published as each step finds it.
	 */
	private final java.util.concurrent.atomic.AtomicReferenceArray<double[]> landedPub;
	private volatile boolean launchedPub;
	/** Last step's totals and per-foot forces (logs, tests). */
	public final double[] lastF = new double[3], lastTau = new double[3];
	public final double[][] lastFeet;
	/** U15: the righting torque this step (world; the caller applies it to the hull as it is - zero while feet hold it). */
	public final double[] airTau = new double[3];
	/** Where each foot pushed from last step (null: it did not). */
	public final double[][] lastAt;
	public volatile int lastUsed;
	// Dimensionless steering reserve from mass per leg and yaw radius of gyration.
	public volatile double mobility=1;

	public CoreHull(int feet) {
		landed = new boolean[feet];
		landAnchor = new double[feet][];
		landedPub = new java.util.concurrent.atomic.AtomicReferenceArray<>(feet);
		lastFeet = new double[feet][3];
		lastAt = new double[feet][];
	}

	/** Physics-thread contact of a READY foot (null: none yet) - the planner takes it over as planted. */
	public double[] landedAt(int i) {
		double[] a = landedPub.get(i);
		return a == null ? null : a.clone();
	}

	public boolean launched() {
		return launchedPub;
	}

	/** How many feet this controller was made for. */
	public int feet() {
		return landed.length;
	}

	/**
	 * One physics step: each foot's force (world) into {@code out[i]} (zero for a foot that gives none); returns how many
	 * feet push.
	 */
	public int step(double now, CoreState s, CoreTargets t, double[][] out) {
		return step(now, 1.0/60, s, t, out);
	}

	public int step(double now, double dt, CoreState s, CoreTargets t, double[][] out) {
		int n = t.foot.length;
		for (double[] o : out) {
			o[0] = o[1] = o[2] = 0.0;
		}
		airTau[0] = airTau[1] = airTau[2] = 0.0;
		if (t.mode != CoreTargets.PUSH && t.mode != CoreTargets.AIR) {
			pushStart=Double.NaN;
			launched = false;
			launchedPub = false;
		}
		int[] st = new int[n];
		for (int i = 0; i < n; i++) {
			st[i] = t.footAt(i, now);
			if (st[i] != CoreTargets.FOOT_READY) {
				landed[i] = false;   // a foot keeps the place it first touched while it is READY
				landedPub.set(i, null);
			}
			lastAt[i] = null;
		}
		double m = s.mass, mg = m * G;
		// feet that push this step
		int[] idx = new int[n];
		double[][] r = new double[n][];
		int k = 0;
		for (int i = 0; i < n; i++) {
			double[] at = null;
			if (st[i] == CoreTargets.FOOT_PLANTED) {
				at = t.anchor[i];
			} else if (st[i] == CoreTargets.FOOT_READY && t.readyB[i] != null) {
				boolean mayLand = !(t.right && s.tilt() > RIGHT_LAND);
				if (!mayLand) {
					// a fall still tipped: not yet
				} else if (!landed[i] && t.surf != null && t.surf[i] != null) {
					// LIMB-9: on its surface (a wall, a ceiling): touching within the tolerance of the plane, or (walking) reaching
					// on to it along its normal while the hip still gets there
					double[] sp = t.surf[i];
					double[] fw = s.toWorld(t.readyB[i]);
					double dist = (fw[0] - sp[0]) * sp[3] + (fw[1] - sp[1]) * sp[4] + (fw[2] - sp[2]) * sp[5] - LimbFootR();
					double[] gp = {fw[0] - sp[3] * dist, fw[1] - sp[4] * dist, fw[2] - sp[5] * dist};
					double[] hw = s.toWorld(t.hipB[i]);
					boolean walking = t.mode == CoreTargets.NORMAL || t.mode == CoreTargets.LIE;
					boolean down = walking && dist > 0 && Math.sqrt(sq(hw[0] - gp[0]) + sq(hw[1] - gp[1]) + sq(hw[2] - gp[2])) <= t.reach[i];
					// only on the face it aimed for: near the planned spot (its plane runs on past the face's edge, over the air)
					boolean onFace = sq(gp[0] - sp[0]) + sq(gp[1] - sp[1]) + sq(gp[2] - sp[2]) <= SURF_SLIP * SURF_SLIP;
					if ((dist <= t.readyTol[i] || down) && onFace) {
						landed[i] = true;
						landAnchor[i] = gp;
						landedPub.set(i, gp.clone());
					}
				} else if (!landed[i] && Double.isFinite(t.ground[i])) {
					// touches where it reaches its ground: at the place it aimed for, or (late contact: MIT Cheetah, Bledt et
					// al.) lower, the leg reaching on down while its hip still gets there - stepping down onto ground lower than
					// planned instead of hanging over it
					double[] fw = s.toWorld(t.readyB[i]);
					double[] gp = {fw[0], t.ground[i] + LimbFootR(), fw[2]};
					double[] hw = s.toWorld(t.hipB[i]);
					boolean aimed = fw[1] - LimbFootR() <= t.ground[i] + t.readyTol[i];
					// (walking only: a jump's landing feet touch where they reach, all together)
					boolean walking = t.mode == CoreTargets.NORMAL || t.mode == CoreTargets.LIE;
					boolean down = walking && fw[1] > gp[1] && Math.sqrt(sq(hw[0] - gp[0]) + sq(hw[1] - gp[1]) + sq(hw[2] - gp[2])) <= t.reach[i];
					if (aimed || down) {
						landed[i] = true;
						landAnchor[i] = gp;
						landedPub.set(i, gp.clone());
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
			lastAt[i] = at;
			r[k] = new double[] {at[0] - s.p[0], at[1] - s.p[1], at[2] - s.p[2]};
			k++;
		}
		lastUsed = k;
		if (s.mass>0 && Double.isFinite(s.inertia[4])) {
			double radius=Math.sqrt(Math.max(0,s.inertia[4]/s.mass));
			mobility=Math.max(0.55,Math.min(1,Math.sqrt(14000*n/s.mass)*Math.min(1,5/Math.max(1,radius))));
		}
		double tl = s.tilt();
		if (t.mode == CoreTargets.AIR || t.right && tl > 5.0 || k == 0 && tl > 45.0 && t.mode != CoreTargets.PUSH) {
			right(s, t.rightRate > 0.0 ? t.rightRate : RIGHT_SLOW);
		} else {
			rightAxis = null;
		}
		launchForce=glideX=glideZ=0;
		if (t.mode == CoreTargets.AIR && t.flight != null) {
			// The VS controller runs faster than the planner. Count physics time once per
			// substep, never replay the launch because the server published a new plan.
			if (!(dt>0 && dt<=.05)) dt=1.0/60;
			if (k == 0) t.flight.apply(now, dt, flightAge, s, this);
			flightAge+=dt;
		} else flightAge=0;
		if (t.mode==CoreTargets.PUSH) {
			if (k>0 && !Double.isFinite(pushStart)) pushStart=now;
			if (!launched && Double.isFinite(pushStart)) {
				double remaining=t.vTakeoff-s.v[1];
				if (remaining<=0.12 || now-pushStart>=0.24) {
					launched=launchedPub=true;
				} else {
					launchForce=m*(G+Math.min(100,remaining*50));
				}
			}
			clearLast();
			return 0;
		}
		if (k == 0 || t.mode == CoreTargets.AIR) {
			clearLast();
			return 0;
		}
		if (t.hN != null && t.mode == CoreTargets.NORMAL) {
			return stepOn(s, t, k, idx, r, m, mg, out);
		}
		// vertical
		double ay;
		{
			double frequency=t.compress ? (t.mode==CoreTargets.LAND ? 9 : 15) : H_W;
			ay = frequency * frequency * (t.yRef - s.p[1]) - 2.0 * H_Z * frequency * (s.v[1] - t.vT[1]);
			if (t.mode == CoreTargets.LAND && s.v[1] < 0.0) {
				double room = Math.max(0.25, s.p[1] - t.yLandMin);
				ay = Math.max(ay, 1.15 * s.v[1] * s.v[1] / (2.0 * room));
			}
			double top = (t.mode == CoreTargets.LAND ? JUMP_PEAK : PEAK) - 1.0;
			// The gripping pads can actively draw the hull down during the S50 charge.
			ay = Math.max((t.compress ? -3.1 : -.9)*G, Math.min((t.compress ? 4.5 : top)*G, ay));
		}
		// horizontal
		double ax = V_K * (t.vT[0] - s.v[0]), az = V_K * (t.vT[2] - s.v[2]);
		// Reject sideways skid and rollback on uneven supports without accelerating the forward command.
		if (k>=2 && t.mode==CoreTargets.NORMAL && (Math.hypot(s.v[0],s.v[2])<1.0 || s.v[0]*t.vT[0]+s.v[2]*t.vT[2] < 0)) {
			double len=Math.hypot(t.vT[0],t.vT[2]);
			double x=len>0.1 ? t.vT[0]/len : 0, z=len>0.1 ? t.vT[2]/len : 0;
			double along=Math.max(0,s.v[0]*x+s.v[2]*z);
			ax-=2.5*(s.v[0]-along*x);
			az-=2.5*(s.v[2]-along*z);
		}
		double ah = Math.hypot(ax, az);
		double cap=t.brakeAccel>0 ? t.brakeAccel : t.dash && k>=2 ? 12 : V_ACC;
		if (ah > cap) {
			ax *= cap / ah;
			az *= cap / ah;
		}
		// zero-moment point (Vukobratovic; Kajita): the ground force passes through com - h a / (g + ay); ask no more
		// acceleration than keeps it inside the feet that push. A trot's diagonal pair then speeds up along its line only -
		// across it the load moving back would roll the hull (the quadruped's 6 deg at 8 m/s). Not in a jump's push.
		if (!t.limp && !t.dash && t.brakeAccel==0 && t.mode != CoreTargets.PUSH && (ax != 0.0 || az != 0.0)) {
			double[][] pts = new double[k][];
			double fy = 0.0;
			for (int j = 0; j < k; j++) {
				pts[j] = new double[] {s.p[0] + r[j][0], s.p[2] + r[j][2]};
				fy += r[j][1];
			}
			double over = Math.max(0.5, LimbFootR() - fy / k) / Math.max(1.0, G + ay);
			if (CorePlanner.margin(pts, k, s.p[0], s.p[2]) + ZMP_PAD >= 0.0
					&& CorePlanner.margin(pts, k, s.p[0] - over * ax, s.p[2] - over * az) + ZMP_PAD < 0.0) {
				double lo = 0.0, hi = 1.0;
				for (int it = 0; it < 12; it++) {
					double u = 0.5 * (lo + hi);
					if (CorePlanner.margin(pts, k, s.p[0] - over * ax * u, s.p[2] - over * az * u) + ZMP_PAD >= 0.0) {
						lo = u;
					} else {
						hi = u;
					}
				}
				ax *= lo;
				az *= lo;
			}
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
		int alive = 0;
		for (int i = 0; i < n; i++) {
			alive += t.foot[i] != CoreTargets.FOOT_LOST ? 1 : 0;
		}
		double[] nMax = new double[k];
		double lever = 0.0;
		for (int j = 0; j < k; j++) {
			// walking: a foot may carry half again its share among the feet down (the split evens out tilt); a jump's push /
			// landing: the peak times its share of the weight among all the legs, no more (U3 / 7a gate 7)
			nMax[j] = peak == PEAK ? peak * mg / k * (k > 1 ? 1.5 : 1.0) : peak * mg / Math.max(1, alive);
			lever = Math.max(lever, Math.hypot(r[j][0], r[j][2]));
		}
		double[][] f = new double[k][3];
		double[] grip = new double[k];
		double[][] nrm = new double[k][];
		for (int j = 0; j < k; j++) {
			int i = idx[j];
			grip[j] = GRIP * mg / Math.max(1, alive);
			nrm[j] = t.normal != null && t.normal[i] != null ? t.normal[i] : CoreForces.UP;
		}
		CoreForces.split(k, r, F, tau, nMax, nrm, grip, CoreForces.MU, mg, Math.max(1.0, lever), f);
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
		// A diagonal pair cannot supply the requested moment around its contact line.
		// Limit the missing moment to the ankle couple available under load.
		if (k>0 && t.mode==CoreTargets.NORMAL && (t.limp || t.dash || t.brakeAccel>0 || t.crossSlope || tl>8 || ut[1]<0.995)) {
			double bound=mg*lever*(k==1 ? 0.95 : 0.5);
			for (int axis=0;axis<3;axis++)
				airTau[axis]=Math.max(-bound,Math.min(bound,tau[axis]-lastTau[axis]));
		}
		return k;
	}

	/**
	 * LIMB-9: on a wall or a ceiling - the height held along the surface normal {@code t.hN} (spring-damper as the vertical),
	 * the velocity within the surface, the weight carried as always (world up), the up to the surface's normal; the feet
	 * pull and shear within their grip (CoreForces).
	 */
	/** LIMB-9: a foot lands on its planned face no further than this from the planned spot (blocks). */
	static final double SURF_SLIP = 0.75;

	private int stepOn(CoreState s, CoreTargets t, int k, int[] idx, double[][] r, double m, double mg, double[][] out) {
		double[] hn = t.hN;
		double err = t.hD - (s.p[0] * hn[0] + s.p[1] * hn[1] + s.p[2] * hn[2]);
		double vn = s.v[0] * hn[0] + s.v[1] * hn[1] + s.v[2] * hn[2];
		double an = Math.max(-2.0 * G, Math.min(2.0 * G, H_W * H_W * err - 2.0 * H_Z * H_W * vn));
		double[] e = {t.vT[0] - s.v[0], t.vT[1] - s.v[1], t.vT[2] - s.v[2]};
		double en = e[0] * hn[0] + e[1] * hn[1] + e[2] * hn[2];
		double[] at = {V_K * (e[0] - en * hn[0]), V_K * (e[1] - en * hn[1]), V_K * (e[2] - en * hn[2])};
		double al = Math.sqrt(at[0] * at[0] + at[1] * at[1] + at[2] * at[2]);
		if (al > V_ACC) {
			for (int c = 0; c < 3; c++) {
				at[c] *= V_ACC / al;
			}
		}
		double[] F = {m * (an * hn[0] + at[0]), m * (G + an * hn[1] + at[1]), m * (an * hn[2] + at[2])};
		double[] u = s.up(), ut = t.upT;
		double[] ee = {u[1] * ut[2] - u[2] * ut[1], u[2] * ut[0] - u[0] * ut[2], u[0] * ut[1] - u[1] * ut[0]};
		double wu = s.w[0] * u[0] + s.w[1] * u[1] + s.w[2] * u[2];
		double[] wt = {s.w[0] - wu * u[0], s.w[1] - wu * u[1], s.w[2] - wu * u[2]};
		double kp = A_W * A_W, kd = 2.0 * A_Z * A_W, yaw = YAW_K * (t.wyT - wu);
		double[] alpha = {kp * ee[0] - kd * wt[0] + yaw * u[0], kp * ee[1] - kd * wt[1] + yaw * u[1], kp * ee[2] - kd * wt[2] + yaw * u[2]};
		double[] tau = CoreState.mul(s.inertia, alpha);
		double[] nMax = new double[k], grip = new double[k];
		double[][] nrm = new double[k][];
		double lever = 0.0;
		for (int j = 0; j < k; j++) {
			int i = idx[j];
			nMax[j] = PEAK * mg / k * (k > 1 ? 1.5 : 1.0);
			grip[j] = GRIP * mg / Math.max(2, k);
			nrm[j] = t.normal != null && t.normal[i] != null ? t.normal[i] : CoreForces.UP;
			lever = Math.max(lever, Math.sqrt(r[j][0] * r[j][0] + r[j][1] * r[j][1] + r[j][2] * r[j][2]));
		}
		double[][] f = new double[k][3];
		CoreForces.splitOn(k, r, F, tau, nMax, nrm, grip, CoreForces.MU, mg, Math.max(1.0, lever), hn, f);
		clearLast();
		for (int j = 0; j < k; j++) {
			int i = idx[j];
			for (int c = 0; c < 3; c++) {
				out[i][c] = f[j][c];
				lastFeet[i][c] = f[j][c];
				lastF[c] += f[j][c];
			}
			lastTau[0] += r[j][1] * f[j][2] - r[j][2] * f[j][1];
			lastTau[1] += r[j][2] * f[j][0] - r[j][0] * f[j][2];
			lastTau[2] += r[j][0] * f[j][1] - r[j][1] * f[j][0];
		}
		// Limited ankle moment with redundant magnetic contacts on a transition.
		if (k >= 3 || (k == 2 && out.length >= 6)) {
			double limit = mg * lever * 0.35;
			for (int c=0;c<3;c++) airTau[c] = Math.max(-limit, Math.min(limit, tau[c]-lastTau[c]));
		}
		return k;
	}

	/** U15: the axis the hull is being turned over about (null: not far over). */
	private double[] rightAxis;

	/** U15: the torque turning the hull's up to world up (its tilt rate damped; its yaw left alone) into {@link #airTau}. */
	private void right(CoreState s, double rate) {
		double[] u = s.up();
		double[] e = {-u[2], 0.0, u[0]};   // u x (0, 1, 0): turning u about it brings u to up
		double sn = Math.sqrt(e[0] * e[0] + e[2] * e[2]), cs = u[1], ang = Math.atan2(sn, cs);
		double[] axis;
		if (sn > 1.0e-6) {
			axis = new double[] {e[0] / sn, 0.0, e[2] / sn};
		} else if (cs < 0.0) {
			axis = s.dirToWorld(new double[] {0.0, 0.0, 1.0});   // upside down exactly: roll about the body's length
		} else {
			axis = new double[3];
		}
		// far over, the shortest way round flips with every wobble: keep turning about the axis it started on
		if (ang > 2.0 && rightAxis != null && axis[0] * rightAxis[0] + axis[1] * rightAxis[1] + axis[2] * rightAxis[2] < 0.0) {
			axis = rightAxis;
		}
		rightAxis = ang > 1.0 ? axis.clone() : null;
		double wu = s.w[0] * u[0] + s.w[1] * u[1] + s.w[2] * u[2];
		double wt = Math.min(rate, 2.0 * ang);   // the tilt rate wanted: the rate given, slowing over the last half radian
		double[] a = new double[3];
		for (int c = 0; c < 3; c++) {
			a[c] = RIGHT_W * (wt * axis[c] - (s.w[c] - wu * u[c]));
		}
		double al = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
		if (al > RIGHT_ACC) {
			for (int c = 0; c < 3; c++) {
				a[c] *= RIGHT_ACC / al;
			}
		}
		double[] tq = CoreState.mul(s.inertia, a);
		System.arraycopy(tq, 0, airTau, 0, 3);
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
