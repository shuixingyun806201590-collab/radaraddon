import com.yourname.radaraddon.limb.LimbJointProfile;
import com.yourname.radaraddon.limb.LimbJointSmooth;
import com.yourname.radaraddon.limb.LimbKinematics;
import com.yourname.radaraddon.limb.LimbTentacleIK;
import com.yourname.radaraddon.limb.LimbTentacleIK2;
import java.io.PrintWriter;
import java.util.Locale;
import java.util.Random;

/**
 * LIMB-IK2 offline checks (plan docs/ai/plans/2026-11-23-limb-tentacle-ik2-motion-upgrade.md §3 P0-A / P0-B, §5): legacy
 * (LimbTentacleIK#solveTick, LimbJointSmooth) against ik2 (LimbTentacleIK2, LimbJointProfile) on 20- and 24-hinge 1x1
 * tentacles (hinges every other cell, the claw after the last). Prints the metrics; -Dcsv=dir writes per-tick joint curves
 * (theta / omega / alpha) for plots. Run: javac -d out -sourcepath src/main/java tools/ai/limb/TentacleIk2Test.java;
 * java -cp out TentacleIk2Test. Exit status 1 on any failure.
 */
public final class TentacleIk2Test {
	static int pass, fail;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "PASS " : "FAIL ") + what);
		if (ok) {
			pass++;
		} else {
			fail++;
		}
	}

	static int[][] hinges(int n) {
		int[][] h = new int[n][];
		for (int j = 0; j < n; j++) {
			h[j] = new int[] {1 + 2 * j, 0, 0, 1};
		}
		return h;
	}

	static double[] comfort(int[][] h) {
		double[] c = new double[2 * h.length];
		// LimbTentacle#standby's scorpion pose without its wave (the first third rising 75 in all, the last curling -85)
		int n = h.length, third = Math.max(1, (int) Math.round(n * 0.35));
		double k = Double.parseDouble(System.getProperty("cscale", "1.0"));
		for (int j = 0; j < n; j++) {
			c[2 * j] = k * (j < third ? 75.0 / third : j >= n - third ? -85.0 / third : 0.0);
			c[2 * j + 1] = 0.0;
		}
		return c;
	}

	static double[] at(int f2, double fwd, double up, double side) {
		double[] fw = LimbKinematics.forward(f2), s = {-fw[2], 0, fw[0]};
		return new double[] {0.5 + fw[0] * fwd + s[0] * side, 0.5 + up, 0.5 + fw[2] * fwd + s[2] * side};
	}

	/** {extent: farthest pivot from the first, arch: farthest pivot off the line first pivot -> target}. */
	static double[] shape(int f2, int[][] h, double[] v, double[] target) {
		double[][] w = new double[h.length][];
		LimbTentacleIK.forward(f2, h, v, LimbTentacleIK.gripRest(f2, new int[] {2 * h.length, 0, 0}), w, null);
		double[] o = w[0];
		double[] d = {target[0] - o[0], target[1] - o[1], target[2] - o[2]};
		double dl = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		double ext = 0, arch = 0;
		for (double[] p : w) {
			double[] r = {p[0] - o[0], p[1] - o[1], p[2] - o[2]};
			double rl = Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]);
			ext = Math.max(ext, rl);
			double t = Math.max(0, Math.min(dl, (r[0] * d[0] + r[1] * d[1] + r[2] * d[2]) / dl));
			double[] q = {r[0] - d[0] / dl * t, r[1] - d[1] / dl * t, r[2] - d[2] / dl * t};
			arch = Math.max(arch, Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2]));
		}
		return new double[] {ext, arch};
	}

	static double overLimit(int[][] h, double[] v) {
		double w = 0;
		for (int j = 0; j < h.length; j++) {
			w = Math.max(w, Math.max(v[2 * j] - LimbKinematics.pitchMax(h[j]), LimbKinematics.pitchMin(h[j]) - v[2 * j]));
			w = Math.max(w, Math.abs(v[2 * j + 1]) - LimbKinematics.YAW_MAX);
		}
		return w;
	}

	static double dist3(double[] a, double[] b) {
		return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
	}

	static double maxDiff(double[] a, double[] b) {
		double m = 0;
		for (int k = 0; k < a.length; k++) {
			m = Math.max(m, Math.abs(a[k] - b[k]));
		}
		return m;
	}

	public static void main(String[] args) throws Exception {
		Locale.setDefault(Locale.ROOT);
		String csv = System.getProperty("csv");
		for (int n : new int[] {20, 24}) {
			int[][] h = hinges(n);
			int[] claw = {2 * n, 0, 0};
			double[] cf = comfort(h);
			for (int f2 = 0; f2 < 4; f2++) {
				double[] grip = LimbTentacleIK.gripRest(f2, claw);
				// 1. reachable random targets from the rest pose, a call a tick: within 0.3 in 20 calls, no angle past a limit
				Random rnd = new Random(1018 + n);
				int ok = 0, total = 40;
				double worst = 0, lim = 0;
				for (int t = 0; t < total; t++) {
					double[] pose = new double[2 * n];
					for (int j = 0; j < n; j++) {
						pose[2 * j] = LimbKinematics.pitchMin(h[j]) + rnd.nextDouble() * (LimbKinematics.pitchMax(h[j]) - LimbKinematics.pitchMin(h[j]));
						pose[2 * j + 1] = (rnd.nextDouble() * 2 - 1) * LimbKinematics.YAW_MAX;
						pose[2 * j] *= 0.35;
					}
					double[] target = LimbTentacleIK.forward(f2, h, pose, grip, null, null);
					double[] v = new double[2 * n];
					LimbTentacleIK2 ik = new LimbTentacleIK2();
					double r = Double.POSITIVE_INFINITY;
					for (int c = 0; c < 20 && r > 0.3; c++) {
						r = ik.solveTick(f2, h, grip, v, target, null, null, null, cf);
					}
					double[] contact = new double[v.length];
					double error = Double.POSITIVE_INFINITY;
					for (int j = 0; j < 20 && error > 0.3; j++) {
						error = ik.motion(f2, h, grip, contact, target, null, null, null, null, null, true, j > 0, false, true);
					}
					if (!(error < 0.5) || overLimit(h, contact) > 1e-9) throw new AssertionError("contact " + error);
					worst = Math.max(worst, r);
					ok += r <= 0.3 ? 1 : 0;
					lim = Math.max(lim, overLimit(h, v));
				}
				check(ok == total && lim <= 1e-9, String.format("%d joints facing %d: ik2 %d/%d reachable targets within 0.3 in 20 ticks (worst %.3f), worst over a limit %.1e",
						n, f2, ok, total, worst, lim));
				// 2. real client 11-18 regression: scene T's five aims in turn, each from the last (the 6.93 fold)
				double[][] seq = {{0, -1, 22}, {9, 4, 26}, {-11, 1, 16}, {4, 9, 12}, {0, 2, 36}};
				double[] v = cf.clone();
				double[] vl = cf.clone();
				LimbTentacleIK2 ik = new LimbTentacleIK2();
				double w2 = 0, wl = 0, jump2 = 0, jumpl = 0;
				for (double[] o : seq) {
					double[] target = at(f2, o[2] * n / 20.0, o[1], o[0]);
					double r = 0, rl = 0;
					for (int c = 0; c < 40; c++) {
						double[] b = v.clone(), bl = vl.clone();
						r = ik.solveTick(f2, h, grip, v, target, null, null, null, cf);
						rl = LimbTentacleIK.solveTick(f2, h, grip, vl, target, null);
						if (c > 0) {   // the first tick of an order: both start a new move
							jump2 = Math.max(jump2, maxDiff(v, b));
							jumpl = Math.max(jumpl, maxDiff(vl, bl));
						}
					}
					w2 = Math.max(w2, r);
					wl = Math.max(wl, rl);
				}
				check(w2 < 0.5, String.format("%d joints facing %d: scene T's five aims in turn - ik2 worst %.3f after 40 ticks (< 0.5; legacy %.3f); largest asked-joint change in a tick after the first: ik2 %.1f, legacy %.1f deg (guides %d)",
						n, f2, w2, wl, jump2, jumpl, ik.switches()));
			}
			// 3. near targets ("a 40-block arm arches wide for something close", card LIMB-10): the arch, from stand-by and straight
			double[][] near = {{6, -3, 0}, {8, -2, 3}, {5, 0, 0}, {10, -4, -4}, {4, -5, 2}, {7, 2, 0}};
			double sumE2 = 0, sumEl = 0, sumA2 = 0, sumAl = 0, worst2 = 0, worstL = 0;
			int cases = 0, legacyStuck = 0;
			for (int f2 = 0; f2 < 4; f2++) {
				double[] grip = LimbTentacleIK.gripRest(f2, claw);
				for (int s0 = 0; s0 < 2; s0++) {
					for (double[] o : near) {
						double[] target = at(f2, o[0], o[1], o[2]);
						double[] v = s0 == 0 ? cf.clone() : new double[2 * n], vl = v.clone();
						LimbTentacleIK2 ik = new LimbTentacleIK2();
						double r = 0, rl = 0;
						for (int c = 0; c < 60; c++) {
							r = ik.solveTick(f2, h, grip, v, target, null, null, null, cf);
							rl = LimbTentacleIK.solveTick(f2, h, grip, vl, target, null);
						}
						double[] s2 = shape(f2, h, v, target), sl = shape(f2, h, vl, target);
						if (csv != null && f2 == 0 && s0 == 0 && n == 20) {
							try (PrintWriter pw = new PrintWriter(new java.io.FileWriter(csv + "/near-shapes.csv", true))) {
								for (int kind = 0; kind < 2; kind++) {
									double[][] wp = new double[n][];
									double[] tip = LimbTentacleIK.forward(f2, h, kind == 0 ? vl : v, grip, wp, null);
									StringBuilder sb = new StringBuilder(java.util.Arrays.toString(o) + "," + (kind == 0 ? "legacy" : "ik2"));
									for (double[] q : wp) sb.append(String.format(Locale.ROOT, ",%.3f,%.3f,%.3f", q[0], q[1], q[2]));
									sb.append(String.format(Locale.ROOT, ",%.3f,%.3f,%.3f", tip[0], tip[1], tip[2]));
									pw.println(sb);
								}
							}
						}
						worst2 = Math.max(worst2, r);
						if (rl > 0.3) {
							legacyStuck++;
							continue;   // compared only where both reach it
						}
						sumE2 += s2[0];
						sumEl += sl[0];
						sumA2 += s2[1];
						sumAl += sl[1];
						worstL = Math.max(worstL, rl);
						cases++;
					}
				}
			}
			System.out.printf("%d joints near targets (%d cases both reach; legacy stuck on %d more): mean extent ik2 %.2f / legacy %.2f blocks, mean arch ik2 %.2f / legacy %.2f, worst residual ik2 %.3f / legacy %.3f%n",
					n, cases, legacyStuck, sumE2 / cases, sumEl / cases, sumA2 / cases, sumAl / cases, worst2, worstL);
			// the sweep (farthest pivot from the base): the spare length kept by the target, not thrown out past it (the arch
			// off the base-target line may rise: the zone goal sends the spare length up, over the target)
			check(worst2 < 0.3 && sumE2 < 0.8 * sumEl, String.format("%d joints: near targets reached (worst %.3f < 0.3) with the mean sweep at least 20%% smaller than legacy (%.2f vs %.2f)",
					n, worst2, sumE2 / cases, sumEl / cases));
		}
		follower(csv);
		pipeline(csv);
		space();
		System.out.println("tentacle ik2: " + pass + "/" + (pass + fail) + " checks passed");
		System.exit(fail == 0 ? 0 : 1);
	}

	/**
	 * The whole tick chain on scene T's aims (20 joints, facing south, from stand-by; 60 ticks each): legacy (solveTick ->
	 * LimbJointSmooth) and ik2 (LimbTentacleIK2 -> LimbJointProfile). The asked joints' largest change in a tick (the first
	 * tick of an order included), the drawn joints' largest speed and acceleration, the residual of the drawn arm at the end.
	 */
	static void pipeline(String csv) throws Exception {
		int n = 20, f2 = 0;
		int[][] h = hinges(n);
		double[] grip = LimbTentacleIK.gripRest(f2, new int[] {2 * n, 0, 0});
		double[] cf = comfort(h);
		double[][] seq = {{0, -1, 22}, {9, 4, 26}, {-11, 1, 16}, {4, 9, 12}, {0, 2, 36}, {0, -3, 6}};
		double[][] out = new double[2][];
		for (int kind = 0; kind < 2; kind++) {
			PrintWriter pw = csv == null ? null : new PrintWriter(csv + "/pipeline-" + (kind == 0 ? "legacy" : "ik2") + ".csv");
			if (pw != null) pw.println("tick,joint,asked,theta,omega,alpha");
			double[] v = cf.clone();
			LimbTentacleIK2 ik = new LimbTentacleIK2();
			com.yourname.radaraddon.limb.LimbJointFollower f = kind == 0 ? new LimbJointSmooth() : new LimbJointProfile();
			f.reset(cf);
			double[] x = cf.clone(), w = new double[2 * n];
			double jump = 0, maxW = 0, maxA = 0, worst = 0;
			long nanos = 0, maxNanos = 0;
			int tick = 0, calls = 0;
			for (double[] o : seq) {
				double[] target = at(f2, o[2], o[1], o[0]);
				for (int c = 0; c < 60; c++, tick++) {
					double[] b = v.clone();
					long t0 = System.nanoTime();
					if (kind == 0) LimbTentacleIK.solveTick(f2, h, grip, v, target, null); else ik.solveTick(f2, h, grip, v, target, null, null, null, cf);
					long dtn = System.nanoTime() - t0;
					if (tick >= 60) {
						nanos += dtn;
						maxNanos = Math.max(maxNanos, dtn);
						calls++;
					}
					jump = Math.max(jump, maxDiff(v, b));
					double[] nx = f.step(v, 150.0);
					for (int k = 0; k < 2 * n; k++) {
						double nw = (nx[k] - x[k]) / 0.05, a = (nw - w[k]) / 0.05;
						maxW = Math.max(maxW, Math.abs(nw));
						maxA = Math.max(maxA, Math.abs(a));
						if (pw != null && (k == 0 || k == 10 || k == 20 || k == 38)) pw.printf(Locale.ROOT, "%d,%d,%.3f,%.3f,%.2f,%.1f%n", tick, k, v[k], nx[k], nw, a);
						w[k] = nw;
						x[k] = nx[k];
					}
				}
				double[] tip = LimbTentacleIK.forward(f2, h, x, grip, null, null);
				if (System.getProperty("v") != null) System.out.printf("  %s aim %s: drawn %.3f asked %.3f%n", kind == 0 ? "legacy" : "ik2", java.util.Arrays.toString(o),
						Math.sqrt((tip[0] - target[0]) * (tip[0] - target[0]) + (tip[1] - target[1]) * (tip[1] - target[1]) + (tip[2] - target[2]) * (tip[2] - target[2])),
						dist3(LimbTentacleIK.forward(f2, h, v, grip, null, null), target));
				worst = Math.max(worst, Math.sqrt((tip[0] - target[0]) * (tip[0] - target[0]) + (tip[1] - target[1]) * (tip[1] - target[1]) + (tip[2] - target[2]) * (tip[2] - target[2])));
			}
			if (pw != null) pw.close();
			out[kind] = new double[] {jump, maxW, maxA, worst};
			System.out.printf("pipeline %s: solve %.3f ms a tick on average, %.2f ms at most (20 joints, after warm-up)%n", kind == 0 ? "legacy" : "ik2", nanos / 1e6 / calls, maxNanos / 1e6);
			System.out.printf("pipeline %s: asked joints' largest change in a tick %.1f deg, drawn joints' largest speed %.0f deg/s, largest acceleration %.0f deg/s², drawn residual after 3 s worst %.3f%n",
					kind == 0 ? "legacy" : "ik2", jump, maxW, maxA, worst);
		}
		// scene P's tracking (22 joints, targets 16 +- 8 ahead, +2 +- 4 up, a new one every second): how far the base joint travels
		int[][] h22 = hinges(22);
		double[] g22 = LimbTentacleIK.gripRest(f2, new int[] {44, 0, 0});
		double[] cf22 = comfort(h22);
		double[] travel = new double[2];
		for (int kind = 0; kind < 2; kind++) {
			double[] v = cf22.clone(), x = cf22.clone();
			LimbTentacleIK2 ik = new LimbTentacleIK2();
			com.yourname.radaraddon.limb.LimbJointFollower f = kind == 0 ? new LimbJointSmooth() : new LimbJointProfile();
			f.reset(cf22);
			double worstEnd = 0;
			for (int k = 0; k < 10; k++) {
				double ang = k * 1.3;
				double[] target = at(f2, 16 + 8 * Math.cos(ang), 2 + 4 * Math.cos(ang * 0.7), 8 * Math.sin(ang));
				for (int c = 0; c < 20; c++) {
					if (kind == 0) LimbTentacleIK.solveTick(f2, h22, g22, v, target, null); else ik.solveTick(f2, h22, g22, v, target, null, null, null, cf22);
					double[] nx = f.step(v, 150.0);
					travel[kind] += Math.abs(nx[0] - x[0]);
					x = nx;
				}
				worstEnd = Math.max(worstEnd, dist3(LimbTentacleIK.forward(f2, h22, v, g22, null, null), target));
			}
			System.out.printf("tracking %s: base joint pitch travel %.0f deg over 10 targets, asked residual at each switch worst %.3f, guides %d%n", kind == 0 ? "legacy" : "ik2", travel[kind], worstEnd, ik.switches());
		}
		double lim = 150.0 / LimbJointProfile.ACCEL_TIME;
		check(out[1][3] < 0.5 && out[1][2] <= lim * 1.01 && out[1][2] < out[0][2], String.format("pipeline: ik2 reaches every aim (worst %.3f < 0.5), the drawn joints' largest acceleration within the follower's limit (%.0f <= %.0f deg/s²; legacy %.0f)",
				out[1][3], out[1][2], lim, out[0][2]));
	}

	/** Closest approach (blocks) of this arm's samples 3 or more hinges apart (pivots and segment middles). */
	static double selfGap(int f2, int[][] h, double[] v) {
		double[][] w = new double[h.length][];
		LimbTentacleIK.forward(f2, h, v, LimbTentacleIK.gripRest(f2, new int[] {2 * h.length, 0, 0}), w, null);
		double best = Double.POSITIVE_INFINITY;
		for (int a = 0; a < h.length; a++) {
			for (int b = a + 3; b < h.length; b++) {
				best = Math.min(best, dist3(w[a], w[b]));
			}
		}
		return best;
	}

	/** P1-A: the arm off itself (near targets), two arms side by side off each other, the stuck watcher. */
	static void space() {
		int n = 20, f2 = 0;
		int[][] h = hinges(n);
		double[] grip = LimbTentacleIK.gripRest(f2, new int[] {2 * n, 0, 0});
		double[] cf = comfort(h);
		double[][] near = {{6, -3, 0}, {8, -2, 3}, {5, 0, 0}, {10, -4, -4}, {4, -5, 2}, {7, 2, 0}, {3, 1, 1}, {5, 3, -2}};
		double worst2 = Double.POSITIVE_INFINITY, worstL = Double.POSITIVE_INFINITY, res = 0;
		for (double[] o : near) {
			double[] target = at(f2, o[0], o[1], o[2]);
			double[] v = cf.clone(), vl = cf.clone();
			LimbTentacleIK2 ik = new LimbTentacleIK2();
			double r = 0;
			for (int c = 0; c < 60; c++) {
				r = ik.solveTick(f2, h, grip, v, target, null, null, null, cf);
				LimbTentacleIK.solveTick(f2, h, grip, vl, target, null);
			}
			res = Math.max(res, r);
			worst2 = Math.min(worst2, selfGap(f2, h, v));
			worstL = Math.min(worstL, selfGap(f2, h, vl));
		}
		check(worst2 > 0.85 && res < 0.3, String.format("P1-A: near targets - the arm's parts 3+ hinges apart stay %.2f apart at the closest (> 0.85; legacy %.2f), residual worst %.3f",
				worst2, worstL, res));
		// two arms side by side (bases 3 apart across), each reaching across the other's way
		double[] sd = {-LimbKinematics.forward(f2)[2], 0, LimbKinematics.forward(f2)[0]};
		double[][] gaps = new double[2][];
		for (int kind = 0; kind < 2; kind++) {
			double[] va = cf.clone(), vb = cf.clone();
			LimbTentacleIK2 ia = new LimbTentacleIK2(), ib = new LimbTentacleIK2();
			double closest = Double.POSITIVE_INFINITY, ra = 0, rb = 0;
			for (int c = 0; c < 80; c++) {
				// b's base is 3 blocks to the side of a's: b's frame = a's frame - 3 * side
				double[] ta = at(f2, 10, -1, 7), tb = at(f2, 10, -1, -7 - 3);   // a reaches past b's base, b past a's: their ways cross
				double[][] wa = new double[n][], wb = new double[n][];
				LimbTentacleIK.forward(f2, h, va, grip, wa, null);
				LimbTentacleIK.forward(f2, h, vb, grip, wb, null);
				double[][] sa = shift(wa, 0), sb = shift(wb, 3);   // in a's frame
				if (kind == 0) {
					ra = LimbTentacleIK.solveTick(f2, h, grip, va, ta, null);
					rb = LimbTentacleIK.solveTick(f2, h, grip, vb, tb, null);
				} else {
					ra = ia.solveTick(f2, h, grip, va, ta, null, null, null, cf, sb);
					rb = ib.solveTick(f2, h, grip, vb, tb, null, null, null, cf, shift(wa, -3));
				}
				if (c > 40) {
					LimbTentacleIK.forward(f2, h, va, grip, wa, null);
					LimbTentacleIK.forward(f2, h, vb, grip, wb, null);
					double[][] pa = shift(wa, 0), pb = shift(wb, 3);
					for (double[] x : pa) for (double[] y : pb) closest = Math.min(closest, dist3(x, y));
				}
			}
			gaps[kind] = new double[] {closest, ra, rb};
		}
		System.out.printf("two arms 3 apart reaching across: closest pivots legacy %.2f, ik2 %.2f (residuals ik2 %.2f / %.2f)%n", gaps[0][0], gaps[1][0], gaps[1][1], gaps[1][2]);
		check(gaps[1][0] > 0.85 && gaps[1][1] < 0.3 && gaps[1][2] < 0.3, String.format("P1-A: two arms crossing each other's way keep %.2f apart at the closest (> 0.85; legacy %.2f) and both reach (%.2f, %.2f)",
				gaps[1][0], gaps[0][0], gaps[1][1], gaps[1][2]));
		// the stuck watcher
		com.yourname.radaraddon.limb.LimbTentacleStuck st = new com.yourname.radaraddon.limb.LimbTentacleStuck();
		double[] o = {0.5, 1.5, 1.5}, far = {0.5, 1.5, 80.0}, wall = {0.5, 1.5, 10.0};
		String said = null;
		for (int c = 0; c < 25 && said == null; c++) said = st.tick(far, 30.0, o, 40.0, false);
		boolean un = "unreachable".equals(said) && !st.frozen(far);
		st.reset();
		said = null;
		int c2 = 0;
		for (; c2 < 80 && said == null; c2++) said = st.tick(wall, 3.0, o, 40.0, true);
		boolean bl = "blocked".equals(said) && st.frozen(wall) && st.frozen(new double[] {0.5, 1.5, 10.4}) && !st.frozen(new double[] {0.5, 1.5, 12.0});
		check(un && bl && c2 == 60, "P1-A: out of reach told after 20 ticks (not held); blocked told after 60 held ticks and held still until the target moves 1 block");
	}

	static double[][] shift(double[][] w, double side) {
		double[] sd = {-LimbKinematics.forward(0)[2], 0, LimbKinematics.forward(0)[0]};
		double[][] o = new double[w.length][];
		for (int i = 0; i < w.length; i++) o[i] = new double[] {w[i][0] + sd[0] * side, w[i][1], w[i][2] + sd[2] * side};
		return o;
	}

	/** P0-B: the joint followers on step moves, a reversal and a moving target - theta / omega / alpha. */
	static void follower(String csv) throws Exception {
		double dt = 0.05;
		String[] names = {"legacy", "ik2"};
		double[][] res = new double[2][];
		for (int kind = 0; kind < 2; kind++) {
			PrintWriter out = csv == null ? null : new PrintWriter(csv + "/follower-" + names[kind] + ".csv");
			if (out != null) out.println("tick,case,target,theta,omega,alpha");
			double maxAccel = 0, maxJerk = 0, firstSpeed = 0, overshoot = 0, settle = 0, bad = 0;
			double[][] cases = {{90, 150}, {30, 150}, {120, 540}, {5, 150}};
			for (int ci = 0; ci <= cases.length + 1; ci++) {
				double[] x0 = {0.0};
				Object f = kind == 0 ? new LimbJointSmooth() : new LimbJointProfile();
				if (f instanceof LimbJointSmooth s) s.reset(x0); else ((LimbJointProfile) f).reset(x0);
				double prevW = 0, prevA = 0, prevX = 0;
				int ticks = 120;
				int settled = -1;
				for (int t = 0; t < ticks; t++) {
					double target, speed;
					if (ci < cases.length) {
						target = cases[ci][0];
						speed = cases[ci][1];
					} else if (ci == cases.length) {
						target = t < 10 ? 90 : -40;   // reversal mid-move
						speed = 150;
					} else {
						target = 40 * Math.sin(2 * Math.PI * 0.4 * t * dt);   // a moving target
						speed = 150;
					}
					double[] o = f instanceof LimbJointSmooth s ? s.step(new double[] {target}, speed) : ((LimbJointProfile) f).step(new double[] {target}, speed);
					double x = o[0];
					double w = (x - prevX) / dt, a = (w - prevW) / dt;
					// normalised by the order's own acceleration limit (speed / ramp; a strike's ramp is shorter)
					double ramp = Math.max(LimbJointProfile.ACCEL_TIME_MIN, LimbJointProfile.ACCEL_TIME * Math.min(1.0, LimbJointProfile.SPEED_REF / speed));
					double accLim = speed / ramp;
					if (t == 0 && ci < cases.length && speed <= LimbJointProfile.SPEED_REF) firstSpeed = Math.max(firstSpeed, Math.abs(w) / cases[ci][1]);
					maxAccel = Math.max(maxAccel, Math.abs(a) / accLim);
					if (t > 0 || ci >= cases.length) {
						maxJerk = Math.max(maxJerk, Math.abs(a - prevA) / dt / accLim);
					}
					if (ci < cases.length) {
						overshoot = Math.max(overshoot, Math.copySign(1, target) * (x - target));
						if (settled < 0 && Math.abs(x - target) < 0.05 && Math.abs(w) < 1) settled = t;
					}
					if (!Double.isFinite(x)) bad++;
					if (out != null) out.printf(Locale.ROOT, "%d,%d,%.3f,%.4f,%.3f,%.2f%n", t, ci, target, x, w, a);
					prevA = a;
					prevW = w;
					prevX = x;
				}
				if (ci == 0) settle = settled * dt;
			}
			if (out != null) out.close();
			res[kind] = new double[] {maxAccel, maxJerk, firstSpeed, overshoot, settle, bad};
			System.out.printf("follower %s: largest |alpha| %.2f x the order's limit, largest |jerk| %.0f x limit /s, first tick %.0f%% of the speed, overshoot %.3f deg, 90-deg move settles in %.2f s, non-finite %d%n",
					names[kind], maxAccel, maxJerk, 100 * firstSpeed, overshoot, settle, (int) bad);
		}
		double[] l = res[0], k = res[1];
		check(k[0] <= 1.0 + 1e-6, String.format("ik2 follower: acceleration within its limit (%.2f x the limit; legacy %.2f x)", k[0], l[0]));
		check(k[2] < 0.2 && k[2] < l[2], String.format("ik2 follower: starts gently (first tick %.0f%% of the speed; legacy %.0f%%)", 100 * k[2], 100 * l[2]));
		check(k[3] <= 0.05 && k[5] == 0, String.format("ik2 follower: no overshoot (%.3f deg), all finite", k[3]));
		check(k[4] > 0 && k[4] < l[4] * 1.6 + 0.3, String.format("ik2 follower: a 90-degree move at 150 deg/s settles in %.2f s (legacy %.2f s)", k[4], l[4]));
	}
}
