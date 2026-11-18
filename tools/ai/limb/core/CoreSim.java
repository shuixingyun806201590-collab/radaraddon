package com.yourname.radaraddon.limb.core;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * LIMB-7a offline bench: a rigid walker body (60 Hz) under gravity, the hull controller's forces at the planted feet
 * (CoreHull, the body as it is now) and its own bottom on the ground; the planner (CorePlanner) at 20 Hz on the body
 * 0..lagjit physics steps old at random (R1's lagjit). Terrain: the old bench's (tools/ai/test_limb_walk.py WalkSim).
 * Prints one "R" line of metrics for tools/ai/test_limb_core.py.
 */
public class CoreSim {
	static final double DT = 1.0 / 60.0, G = 9.81;
	static String terrain = "flat";
	static int W = 5, D = 8;

	static double groundAt(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		int u = -bz - 12;
		switch (terrain) {
			case "hill": {
				if (u < 0) return 0;
				if (u < 18) return u / 3 + 1;
				if (u < 30) return 6;
				if (u < 48) return 6 - (u - 30) / 3;
				return 0;
			}
			case "steep": {
				if (u < 0) return 0;
				if (u < 10) return u / 2 + 1;
				if (u < 22) return 5;
				if (u < 32) return 5 - (u - 22) / 2;
				return 0;
			}
			case "logs": {
				if (u < 0) return 0;
				if (u < 36) return u % 9 == 4 ? 1 : 0;
				return 0;
			}
			case "forest": {
				if (u < 0) return 0;
				int lift = u >= 16 && u < 34 ? 1 : 0;
				if (u % 11 == 6) return lift + 1;
				long h = ((long) bx * 73856093L) ^ ((long) bz * 19349663L) ^ 0x2545F4914F6CDD1DL;
				h ^= (h >>> 13); h *= 0x9E3779B97F4A7C15L; h ^= (h >>> 29);
				if ((bx < -3 || bx > 8) && Math.floorMod(h, 5) == 0) return lift + 6;
				return lift + (Math.floorMod(h, 10) < 3 ? 1 : 0);
			}
			case "rough": {
				if (u < 0) return 0;
				long h = ((long) (bx >> 1) * 73856093L) ^ ((long) (bz >> 1) * 19349663L) ^ 0x5DEECE66DL;
				h ^= (h >>> 13); h *= 0x9E3779B97F4A7C15L; h ^= (h >>> 29);
				int r = (int) Math.floorMod(h, 10);
				return r < 5 ? 0 : r < 8 ? 1 : 2;
			}
			default: return 0;
		}
	}

	/** Course length (blocks north of the start) of each terrain: progress past it counts as through. */
	static double courseEnd() {
		return switch (terrain) {
			case "hill" -> 12 + 48 + 4;
			case "steep" -> 12 + 32 + 4;
			case "logs" -> 12 + 36 + 4;
			case "forest" -> 12 + 40;
			case "rough" -> 12 + 40;
			default -> 0;
		};
	}

	public static void main(String[] a) {
		String layout = "four";
		double secs = 20, speed = 0, stopAt = Double.NaN, turn = 0, turnAt = Double.POSITIVE_INFINITY, kickV = 0, kickAt = Double.NaN;
		double jumpAt = Double.NaN, loseAt = Double.NaN, mass = 40000, spin = 0;
		int lagJit = 0, loseLeg = -1;
		long seed = 1;
		boolean legs3 = false;
		for (String s : a) {
			if (s.startsWith("layout=")) layout = s.substring(7);
			else if (s.startsWith("terrain=")) terrain = s.substring(8);
			else if (s.startsWith("secs=")) secs = Double.parseDouble(s.substring(5));
			else if (s.startsWith("speed=")) speed = Double.parseDouble(s.substring(6));
			else if (s.startsWith("stop=")) stopAt = Double.parseDouble(s.substring(5));
			else if (s.startsWith("turn=")) { String[] p = s.substring(5).split("@"); turn = Double.parseDouble(p[0]); turnAt = Double.parseDouble(p[1]); }
			else if (s.startsWith("spin=")) spin = Double.parseDouble(s.substring(5));
			else if (s.startsWith("kick=")) { String[] p = s.substring(5).split("@"); kickV = Double.parseDouble(p[0]); kickAt = Double.parseDouble(p[1]); }
			else if (s.startsWith("jump@")) jumpAt = Double.parseDouble(s.substring(5));
			else if (s.startsWith("lose=")) { String[] p = s.substring(5).split("@"); loseLeg = Integer.parseInt(p[0]); loseAt = Double.parseDouble(p[1]); }
			else if (s.startsWith("lagjit=")) lagJit = Integer.parseInt(s.substring(7));
			else if (s.startsWith("seed=")) seed = Long.parseLong(s.substring(5));
			else if (s.startsWith("mass=")) mass = Double.parseDouble(s.substring(5));
			else if (s.equals("legs3")) legs3 = true;
		}
		java.util.Random rnd = new java.util.Random(seed);
		// ---- the walker -------------------------------------------------------------------------------------------
		double[][] bases;
		int[] f2;
		int[][] hinges = legs3 ? new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}} : new int[][] {{1, 0, 0, 1}, {4, 0, 0, 1}};
		int[] footCell = {7, 0, 0};
		boolean swivel = false;
		double[] dir = {0, 0, -1};
		switch (layout) {
			case "hexside" -> {
				W = 5; D = 12;
				bases = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5.5}, {W, 1, 5.5}, {-1, 1, D - 2}, {W, 1, D - 2}};
				f2 = new int[] {1, 3, 1, 3, 1, 3};
				hinges = new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
				swivel = true;
			}
			case "oct" -> {
				// eight legs out of the hull's sides (a buildable octopod: no leg runs through another's base)
				W = 5; D = 16;
				bases = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, 5.5}, {W, 1, 5.5}, {-1, 1, 9.5}, {W, 1, 9.5}, {-1, 1, D - 2}, {W, 1, D - 2}};
				f2 = new int[] {1, 3, 1, 3, 1, 3, 1, 3};
				hinges = new int[][] {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}};
				swivel = true;
			}
			default -> {
				W = 5; D = 8;
				bases = new double[][] {{-1, 1, 1}, {W, 1, 1}, {-1, 1, D - 2}, {W, 1, D - 2}};
				f2 = new int[] {2, 2, 0, 0};
			}
		}
		int n = bases.length;
		CoreLeg[] legs = new CoreLeg[n];
		for (int i = 0; i < n; i++) {
			legs[i] = new CoreLeg(bases[i], f2[i], hinges, footCell, swivel);
		}
		double[][] boxes = new double[n + 1][];
		boxes[0] = new double[] {0, 0, 0, W, 2, D};
		for (int i = 0; i < n; i++) {
			boxes[i + 1] = new double[] {bases[i][0], bases[i][1], bases[i][2], bases[i][0] + 1, bases[i][1] + 1, bases[i][2] + 1};
		}
		double[] comB = {W / 2.0, 1.0, D / 2.0};
		CorePlanner plan = new CorePlanner(legs, comB, boxes);
		plan.setDirection(comB, dir);
		CoreHull hull = new CoreHull(n);
		CoreGround ground = (x, z) -> groundAt(x + 0.5, z + 0.5);
		// body inertia (box W x 2 x D)
		double ix = mass / 12.0 * (4 + D * D), iy = mass / 12.0 * (W * W + D * D), iz = mass / 12.0 * (W * W + 4);
		CoreState s = new CoreState();
		s.mass = mass;
		System.arraycopy(comB, 0, s.comB, 0, 3);
		s.p[0] = comB[0];
		s.p[1] = plan.h0;
		s.p[2] = comB[2];
		s.setInertia(ix, iy, iz);
		plan.plantAll(s, ground);
		// ---- run --------------------------------------------------------------------------------------------------
		CoreState[] hist = new CoreState[8];
		for (int k = 0; k < hist.length; k++) hist[k] = s.copy();
		CoreCommand cmd = new CoreCommand();
		cmd.dir = dir;
		double[][] forces = new double[n][3];
		CoreTargets tg = plan.tick(0.0, s, cmd, ground, hull);
		double standY = s.p[1];
		double[] start = s.p.clone();
		double startYaw = plan.heading(s);
		double tiltMax = 0, tiltWalk = 0, beltSecs = 0, volHull = 0, volLegs = 0, volGround = 0, missMax = 0, loadMax = 0, rise = 0;
		double stopTime = Double.NaN, vSum = 0, vN = 0, yawDrift = 0, settleT = Double.NaN, landTilt = 0, landT = Double.NaN;
		double tiltAfterLose = 0, yawStart = Double.NaN, spun = 0, lastYaw = startYaw, spinT = Double.NaN;
		double accT = Double.NaN, turned1 = Double.NaN, yawAtTurn = Double.NaN;
		boolean lost = false, lyingEnd = false;
		int steps = (int) Math.round(secs / DT);
		for (int step = 0; step <= steps; step++) {
			double t = step * DT;
			// ---- server tick ------------------------------------------------------------------------------------------
			if (step % 3 == 0) {
				cmd.speed = t >= 1.0 && (Double.isNaN(stopAt) || t < stopAt) ? speed : 0.0;
				cmd.turn = t >= turnAt && (Double.isNaN(stopAt) || t < stopAt) ? turn : spin != 0 && t >= 1.0 ? spin : 0.0;
				cmd.jump = Double.isFinite(jumpAt) && t >= jumpAt && t < jumpAt + 0.2;
				if (loseLeg >= 0 && !lost && t >= loseAt) {
					plan.lose(loseLeg, s);
					lost = true;
				}
				int lag = lagJit > 0 ? rnd.nextInt(lagJit + 1) : 0;
				CoreState seen = hist[Math.min(hist.length - 1, lag)];
				tg = plan.tick(t, seen, cmd, ground, hull);
				if (System.getenv("CORE_LEG") != null) {
					int li = Integer.parseInt(System.getenv("CORE_LEG"));
					if (plan.poses[li] != null && t >= Double.parseDouble(System.getenv().getOrDefault("CORE_LEG_T", "0"))) System.out.printf(java.util.Locale.ROOT, "L t %.2f mode %d foot %s yaw %.1f miss %.2f hipB %s neutral %s%n", t, plan.mode[li],
							java.util.Arrays.toString(java.util.Arrays.stream(plan.poses[li].foot).map(x -> Math.round(x * 100) / 100.0).toArray()), plan.poses[li].yaw, plan.poses[li].miss,
							java.util.Arrays.toString(legs[li].hip), java.util.Arrays.toString(java.util.Arrays.stream(legs[li].neutral()).map(x -> Math.round(x * 100) / 100.0).toArray()));
				}
				// clipping volume of every leg (bench check)
				double[][][] wps = new double[n][][];
				for (int i = 0; i < n; i++) {
					CorePose p = plan.poses[i];
					if (p == null) continue;
					missMax = plan.mode[i] == CoreTargets.FOOT_PLANTED ? Math.max(missMax, p.miss) : missMax;
					final int own = i;
					double vh0 = volHull;
					volHull = Math.max(volHull, CoreClip.volume(p.points, legs[i].radius, 0.12, (x, y, z) -> {
						if (Math.pow(x - legs[own].hip[0], 2) + Math.pow(y - legs[own].hip[1], 2) + Math.pow(z - legs[own].hip[2], 2) < 0.81) return false;
						for (double[] b : boxes) if (x > b[0] && x < b[3] && y > b[1] && y < b[4] && z > b[2] && z < b[5]) return true;
						return false;
					}));
					if (System.getenv("CORE_CLIP") != null && volHull > vh0 + 1e-4) System.out.printf(java.util.Locale.ROOT, "C hull t %.2f leg %d mode %d vol %.4f yaw %.1f pitch %s%n", t, i, plan.mode[i], volHull, p.yaw, java.util.Arrays.toString(p.pitch));
					wps[i] = new double[p.points.length][];
					for (int k = 0; k < p.points.length; k++) wps[i][k] = s.toWorld(p.points[k]);
					final double[] footW = wps[i][wps[i].length - 1];
					final double fr = legs[i].footR + 0.05;
					double vg0 = volGround, vgi = CoreClip.volume(wps[i], legs[i].radius, 0.12, (x, y, z) -> {
						if (Math.pow(x - footW[0], 2) + Math.pow(y - footW[1], 2) + Math.pow(z - footW[2], 2) < fr * fr) return false;
						return y < groundAt(x, z) - 1.0e-6 + 0.0 * 0;
					});
					volGround = Math.max(volGround, vgi);
					if (System.getenv("CORE_CLIP") != null && vgi > 0.02) System.out.printf(java.util.Locale.ROOT, "C gnd t %.2f leg %d mode %d vol %.4f foot %s%n", t, i, plan.mode[i], vgi,
							java.util.Arrays.toString(java.util.Arrays.stream(p.foot).map(x -> Math.round(x * 100) / 100.0).toArray()));
				}
				for (int i = 0; i < n; i++) {
					for (int j = i + 1; j < n; j++) {
						if (plan.poses[i] == null || plan.poses[j] == null) continue;
						final double[][] pj = plan.poses[j].points;
						final double rj = legs[j].radius;
						double vl0 = volLegs;
						final int ii = i, jj = j;
						volLegs = Math.max(volLegs, CoreClip.volume(plan.poses[i].points, legs[i].radius, 0.12, (x, y, z) -> {
							for (int k = 0; k + 1 < pj.length; k++) {
								if (CoreClip.segDist(new double[] {x, y, z}, new double[] {x, y, z}, pj[k], pj[k + 1]) < rj) return true;
							}
							return false;
						}));
						if (System.getenv("CORE_CLIP") != null && volLegs > vl0 + 1e-4) System.out.printf(java.util.Locale.ROOT, "C legs t %.2f legs %d(%d) %d(%d) vol %.4f foot %s %s%n", t, ii, plan.mode[ii], jj, plan.mode[jj], volLegs,
								java.util.Arrays.toString(plan.poses[ii].foot), java.util.Arrays.toString(plan.poses[jj].foot));
					}
				}
			}
			// ---- physics step -------------------------------------------------------------------------------------
			if (Double.isFinite(kickAt) && Math.abs(t - kickAt) < DT / 2) {
				double[] rw = s.dirToWorld(new double[] {-dir[2], 0, dir[0]});
				s.v[0] += rw[0] * kickV;
				s.v[2] += rw[2] * kickV;
			}
			hull.step(t, s, tg, forces);
			double[] F = {0, -mass * G, 0}, tau = {0, 0, 0};
			for (int i = 0; i < n; i++) {
				double[] at = hull.lastAt[i];
				if (at == null || forces[i][1] == 0 && forces[i][0] == 0 && forces[i][2] == 0) continue;
				double[] r = {at[0] - s.p[0], at[1] - s.p[1], at[2] - s.p[2]};
				F[0] += forces[i][0]; F[1] += forces[i][1]; F[2] += forces[i][2];
				tau[0] += r[1] * forces[i][2] - r[2] * forces[i][1];
				tau[1] += r[2] * forces[i][0] - r[0] * forces[i][2];
				tau[2] += r[0] * forces[i][1] - r[1] * forces[i][0];
				loadMax = Math.max(loadMax, forces[i][1] / (mass * G / n));
			}
			// the hull's own bottom on the ground
			boolean touching = false;
			int pts = 0;
			for (int ix2 = 0; ix2 <= W; ix2++) {
				for (int iz2 = 0; iz2 <= D; iz2++) {
					double[] w = s.toWorld(new double[] {ix2, 0, iz2});
					double top = groundAt(w[0], w[2]), depth = top - w[1];
					if (depth > 0 && depth < 1.5) {
						double[] r = {w[0] - s.p[0], w[1] - s.p[1], w[2] - s.p[2]};
						double[] vp = {s.v[0] + s.w[1] * r[2] - s.w[2] * r[1], s.v[1] + s.w[2] * r[0] - s.w[0] * r[2], s.v[2] + s.w[0] * r[1] - s.w[1] * r[0]};
						double k = mass * G / (0.05 * 6), c = 2 * Math.sqrt(k * mass / 6);
						double fn = Math.max(0, k * depth - c * vp[1]);
						double ft = 0.6 * fn, vt = Math.hypot(vp[0], vp[2]);
						double fx = vt > 1e-6 ? -vp[0] / vt * Math.min(ft, mass / 6 * vt / DT * 0.3) : 0, fz = vt > 1e-6 ? -vp[2] / vt * Math.min(ft, mass / 6 * vt / DT * 0.3) : 0;
						F[0] += fx; F[1] += fn; F[2] += fz;
						tau[0] += r[1] * fz - r[2] * fn;
						tau[1] += r[2] * fx - r[0] * fz;
						tau[2] += r[0] * fn - r[1] * fx;
						touching = true;
						pts++;
					}
				}
			}
			// integrate
			for (int c = 0; c < 3; c++) s.v[c] += F[c] / mass * DT;
			double[] iw = CoreState.mul(s.inertia, s.w);
			double[] gyro = {s.w[1] * iw[2] - s.w[2] * iw[1], s.w[2] * iw[0] - s.w[0] * iw[2], s.w[0] * iw[1] - s.w[1] * iw[0]};
			double[] dw = CoreState.mul(s.invInertia, new double[] {tau[0] - gyro[0], tau[1] - gyro[1], tau[2] - gyro[2]});
			for (int c = 0; c < 3; c++) s.w[c] += dw[c] * DT;
			for (int c = 0; c < 3; c++) s.p[c] += s.v[c] * DT;
			double[] dq = {0, s.w[0] * DT * 0.5, s.w[1] * DT * 0.5, s.w[2] * DT * 0.5};
			double[] qd = CraneRigMath.mul(dq, s.q);
			s.q = CraneRigMath.normalize(new double[] {s.q[0] + qd[0], s.q[1] + qd[1], s.q[2] + qd[2], s.q[3] + qd[3]});
			s.setInertia(ix, iy, iz);
			for (int k = hist.length - 1; k > 0; k--) hist[k] = hist[k - 1];
			hist[0] = s.copy();
			// ---- metrics ------------------------------------------------------------------------------------------
			double tilt = s.tilt();
			tiltMax = Math.max(tiltMax, tilt);
			boolean lyingNow = plan.lying;
			if (touching && !lyingNow && plan.jump == CorePlanner.JUMP_NONE) beltSecs += DT;
			double vh = Math.hypot(s.v[0], s.v[2]);
			if (t > secs * 0.5 && (Double.isNaN(stopAt) || t < stopAt) && speed > 0) { vSum += vh; vN++; }
			if (Double.isFinite(stopAt) && t >= stopAt && Double.isNaN(stopTime) && vh < 0.3 && Math.abs(plan.vCmd) < 1e-9) stopTime = t - stopAt;
			if (speed > 0 && t >= 1.0 && Double.isNaN(accT) && vh >= 0.9 * Math.min(speed, plan.vMax)) accT = t - 1.0;
			if (turn != 0 && t >= turnAt && Double.isNaN(yawAtTurn)) yawAtTurn = plan.heading(s);
			if (turn != 0 && Double.isFinite(yawAtTurn) && Double.isNaN(turned1) && t >= turnAt + 1.0) turned1 = Math.toDegrees(Math.abs(CorePlanner.wrap(plan.heading(s) - yawAtTurn)));
			double yaw = plan.heading(s);
			if (turn == 0 && spin == 0) yawDrift = Math.max(yawDrift, Math.abs(Math.toDegrees(CorePlanner.wrap(yaw - startYaw))));
			if (spin != 0) {
				spun += Math.toDegrees(CorePlanner.wrap(yaw - lastYaw));
				if (Double.isNaN(spinT) && Math.abs(spun) >= 360) spinT = t - 1.0;
			}
			lastYaw = yaw;
			if (Double.isFinite(jumpAt) && t > jumpAt) {
				rise = Math.max(rise, s.p[1] - standY);
				if (plan.jump == CorePlanner.JUMP_LAND || plan.jump == CorePlanner.JUMP_NONE && Double.isFinite(landT)) landTilt = Math.max(landTilt, tilt);
				if (plan.jump == CorePlanner.JUMP_LAND && Double.isNaN(landT)) landT = t;
				if (Double.isFinite(landT) && Double.isNaN(settleT) && plan.jump == CorePlanner.JUMP_NONE && Math.abs(s.v[1]) < 0.3 && Math.abs(s.p[1] - standY) < 0.5)
					settleT = t - landT;
			}
			if (lost && t > loseAt) tiltAfterLose = Math.max(tiltAfterLose, tilt);
			if (System.getenv("CORE_TRACE") != null && step % 3 == 0 && t >= Double.parseDouble(System.getenv("CORE_TRACE"))) {
				StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT, "T %.2f tilt %.2f v %.2f y %.2f yref %.2f F %.0f %.0f %.0f used %d |", t, tilt,
						Math.hypot(s.v[0], s.v[2]), s.p[1], tg.yRef, hull.lastF[0], hull.lastF[1], hull.lastF[2], hull.lastUsed));
				for (int i = 0; i < n; i++) sb.append(String.format(java.util.Locale.ROOT, " %d:%d%s%.2f/%.0f", i, plan.mode[i], plan.group[i] == 0 ? "a" : "b",
						plan.poses[i] == null ? -1 : plan.poses[i].miss, hull.lastFeet[i][1] / 1000));
				System.out.println(sb);
			}
			if (!(s.p[1] > -50) || !Double.isFinite(s.p[1])) break;
		}
		lyingEnd = plan.lying;
		double[] dw = s.dirToWorld(dir);
		double prog = (s.p[0] - start[0]) * dir[0] + (s.p[2] - start[2]) * dir[2];
		prog = -(s.p[2] - start[2]);   // north
		System.out.printf(java.util.Locale.ROOT,
				"R %s %.3f %.2f %.2f %.3f %.4f %.4f %.4f %.3f %.2f %.2f %.3f %.2f %.2f %.2f %.2f %.2f %.3f %d %.3f %.3f %.3f %.1f%n",
				layout, vN > 0 ? vSum / vN : 0.0, tiltMax, yawDrift, beltSecs, volHull, volLegs, volGround, missMax, loadMax, rise,
				Double.isNaN(stopTime) ? -1.0 : stopTime, Double.isNaN(spinT) ? -1.0 : spinT, landTilt, Double.isNaN(settleT) ? -1.0 : settleT,
				tiltAfterLose, prog, plan.strideMax, lyingEnd ? 1 : 0, plan.vMax, s.tilt(), Double.isNaN(accT) ? -1.0 : accT, Double.isNaN(turned1) ? -1.0 : turned1);
	}
}
