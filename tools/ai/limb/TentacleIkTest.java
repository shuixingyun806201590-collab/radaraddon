import com.yourname.radaraddon.limb.LimbKinematics;
import com.yourname.radaraddon.limb.LimbTentacleIK;
import com.yourname.radaraddon.limb.LimbTentacleSolid;
import com.yourname.radaraddon.limb.LimbTentacleWay;
import java.util.Random;

/**
 * LIMB-10 offline check of LimbTentacleIK (card 2026-11-18-limb10-tentacle-claw.md §4 item 1): a 20-hinge 1x1 tentacle
 * (hinges every other cell, the claw on cell 40), facing each way. Reachable targets (the grip point of random joint
 * angles) from the rest pose, a call a tick: within 0.3 blocks in 20 calls, no angle past its limit; the forward
 * kinematics agrees with LimbKinematics#carry; a target out of reach: finite, nearer than at the start; an approach
 * direction: the claw points within 25 degrees of it. Run: javac -d out -sourcepath src/main/java TentacleIkTest.java;
 * java -cp out TentacleIkTest. Exit status 1 on any failure.
 */
public final class TentacleIkTest {
	static int pass, fail;

	static void check(boolean ok, String what) {
		if (System.getProperty("v") != null) {
			System.out.println((ok ? "PASS " : "FAIL ") + what);
		}
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL " + what);
		}
	}

	/** The tick's solve (LimbTentacleIK#solveTick); -Dplain=1: the bare warm solve (shows the old failure). */
	static final boolean TICK = System.getProperty("plain") == null;

	public static void main(String[] a) {
		int n = 20;
		int[][] hinges = new int[n][];
		for (int j = 0; j < n; j++) {
			hinges[j] = new int[] {1 + 2 * j, 0, 0, 1};
		}
		int[] claw = {2 * n, 0, 0};
		Random rnd = new Random(1018);
		for (int f2 = 0; f2 < 4; f2++) {
			double[] grip = LimbTentacleIK.gripRest(f2, claw);
			// forward kinematics = LimbKinematics#carry of the grip point on the last segment
			double worstFk = 0;
			for (int t = 0; t < 20; t++) {
				double[] v = randomPose(rnd, n);
				double[] mine = LimbTentacleIK.forward(f2, hinges, v, grip, null, null);
				double[] ref = LimbKinematics.carry(LimbKinematics.solve(f2, hinges, v), hinges, f2, n - 1, grip[0], grip[1], grip[2]);
				worstFk = Math.max(worstFk, dist(mine, ref));
			}
			check(worstFk < 1e-9, "facing " + f2 + ": forward kinematics = LimbKinematics#carry (worst " + worstFk + ")");
			int ok = 0, total = 50, calls = 0;
			double worst = 0, worstLimit = 0;
			for (int t = 0; t < total; t++) {
				double[] target = LimbTentacleIK.forward(f2, hinges, randomPose(rnd, n), grip, null, null);
				double[] v = new double[2 * n];
				double r = Double.POSITIVE_INFINITY;
				int c = 0;
				while (c < 20 && r > 0.3) {
					r = LimbTentacleIK.solve(f2, hinges, grip, v, target, null);
					c++;
				}
				calls += c;
				worst = Math.max(worst, r);
				ok += r <= 0.3 ? 1 : 0;
				for (int j = 0; j < n; j++) {
					worstLimit = Math.max(worstLimit, Math.max(v[2 * j] - LimbKinematics.pitchMax(hinges[j]), LimbKinematics.pitchMin(hinges[j]) - v[2 * j]));
					worstLimit = Math.max(worstLimit, Math.abs(v[2 * j + 1]) - LimbKinematics.YAW_MAX);
				}
			}
			check(ok == total, String.format("facing %d: %d/%d reachable targets within 0.3 in 20 calls (worst %.3f, %.1f calls each)", f2, ok, total, worst,
					calls / (double) total));
			check(worstLimit <= 1e-9, "facing " + f2 + ": no angle past its limit (worst over by " + worstLimit + ")");
			System.out.printf("facing %d: reachable %d/%d, worst residual %.3f, %.1f calls each%n", f2, ok, total, worst, calls / (double) total);
			// out of reach: finite and nearer
			double[] far = {grip[0] + 200, grip[1] + 150, grip[2] - 120};
			double[] v = new double[2 * n];
			double before = dist(LimbTentacleIK.forward(f2, hinges, v, grip, null, null), far);
			double r = 0;
			for (int c = 0; c < 10; c++) {
				r = LimbTentacleIK.solve(f2, hinges, grip, v, far, null);
			}
			boolean finite = true;
			for (double x : v) {
				finite &= Double.isFinite(x);
			}
			check(finite && Double.isFinite(r) && r < before, String.format("facing %d: out of reach stays finite and comes nearer (%.1f -> %.1f)", f2, before, r));
			// approach from above: the claw points down at a point on the ground in front
			double[] fw = LimbKinematics.forward(f2);
			double[] ground = {0.5 + fw[0] * 18, -6.0, 0.5 + fw[2] * 18};
			double[] down = {0, -1, 0};
			v = new double[2 * n];
			for (int c = 0; c < 30; c++) {
				r = LimbTentacleIK.solve(f2, hinges, grip, v, ground, down);
			}
			double[] tip = LimbTentacleIK.forward(f2, hinges, v, grip, null, null);
			double ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, -tip[4]))));
			check(r < 0.3 && ang < 25.0, String.format("facing %d: from above to a ground point 18 ahead, 6 down: residual %.3f, claw %.1f deg off down", f2, r, ang));
		}
		// real client 11-18 (scene T after K): the five aims one after another, each from the last solution - the fifth
		// (+0 +2 +36: the arm nearly straight) stayed 6.93 off from the fourth's folded pose (warm start in a local minimum)
		double[][] seq = {{0, -1, 22}, {9, 4, 26}, {-11, 1, 16}, {4, 9, 12}, {0, 2, 36}};
		for (int f2 = 0; f2 < 4; f2++) {
			double[] grip = LimbTentacleIK.gripRest(f2, claw);
			// from the stand-by pose (LimbTentacle#standby without its wave: the first third rising 75, the last curling -85)
			double[] v = new double[2 * n];
			int third = (int) Math.round(n * 0.35);
			for (int j = 0; j < n; j++) {
				v[2 * j] = j < third ? 75.0 / third : j >= n - third ? -85.0 / third : 0.0;
			}
			double[] fw = LimbKinematics.forward(f2), side = {-fw[2], 0, fw[0]};
			double worst = 0;
			for (double[] o : seq) {
				double[] target = {0.5 + fw[0] * o[2] + side[0] * o[0], 0.5 + o[1], 0.5 + fw[2] * o[2] + side[2] * o[0]};
				double r = Double.NaN;
				for (int call = 0; call < 40; call++) {
					r = TICK ? LimbTentacleIK.solveTick(f2, hinges, grip, v, target, null) : LimbTentacleIK.solve(f2, hinges, grip, v, target, null);
				}
				worst = Math.max(worst, r);
			}
			check(worst < 0.5, String.format("facing %d: scene T's five aims in turn (each from the last), worst %.3f after 40 calls (< 0.5)", f2, worst));
		}
		avoid();
		way();
		System.out.println("tentacle ik: " + pass + "/" + (pass + fail) + " checks passed");
		System.exit(fail == 0 ? 0 : 1);
	}

	// ---- LIMB-14c (user 11-19 「这穿墙是无法解决了吗」): the IK steers the segments out of solid blocks ----

	/** Solid boxes {x0, y0, z0, x1, y1, z1} (limb frame); the way out as LimbTentacleClearance#solidFor gives it. */
	static LimbTentacleSolid boxes(double[][] bs) {
		return (x, y, z) -> {
			double[] in = null;
			for (double[] b : bs) {
				if (x > b[0] && x < b[3] && y > b[1] && y < b[4] && z > b[2] && z < b[5]) {
					in = b;
					break;
				}
			}
			if (in == null) {
				return null;
			}
			double[][] f = {{1, 0, 0, in[3] - x}, {-1, 0, 0, x - in[0]}, {0, 1, 0, in[4] - y}, {0, -1, 0, y - in[1]}, {0, 0, 1, in[5] - z}, {0, 0, -1, z - in[2]}};
			java.util.Arrays.sort(f, java.util.Comparator.comparingDouble(q -> q[3]));
			for (double[] q : f) {
				double d = q[3] + 0.02, ex = x + q[0] * d, ey = y + q[1] * d, ez = z + q[2] * d;
				boolean blocked = false;
				for (double[] b : bs) {
					blocked |= ex > b[0] && ex < b[3] && ey > b[1] && ey < b[4] && ez > b[2] && ez < b[5];
				}
				if (!blocked) {
					return new double[] {q[0], q[1], q[2], q[3]};
				}
			}
			return new double[] {0, 1, 0, in[4] - y + 1.0};
		};
	}

	/**
	 * Part j's sample points (rest frame): cells 1 + 2j and 2 + 2j along the limb - centre and 0.4 out along each axis (as
	 * LimbTentacleClearance#restCells) - the last part's claw cell (2n) at its centre only.
	 */
	static double[][][] cells(int f2, int n, double inset) {
		double[] fw = LimbKinematics.forward(f2);
		double[][] off = {{0, 0, 0}, {inset, 0, 0}, {-inset, 0, 0}, {0, inset, 0}, {0, -inset, 0}, {0, 0, inset}, {0, 0, -inset}};
		double[][][] out = new double[n][][];
		for (int j = 0; j < n; j++) {
			java.util.List<double[]> l = new java.util.ArrayList<>();
			for (int k = 1 + 2 * j; k <= 2 + 2 * j && k < 2 * n; k++) {
				for (double[] o : off) {
					l.add(new double[] {0.5 + fw[0] * k + o[0], 0.5 + o[1], 0.5 + fw[2] * k + o[2]});
				}
			}
			if (j == n - 1) {
				l.add(new double[] {0.5 + fw[0] * 2 * n, 0.5, 0.5 + fw[2] * 2 * n});
			}
			out[j] = l.toArray(new double[0][]);
		}
		return out;
	}

	/** The deepest any of the points goes into the boxes (0: none in), the pose {@code v}. */
	static double deepest(int f2, int[][] hinges, double[] v, double[][][] pts, LimbTentacleSolid solid, boolean skipClaw) {
		int n = hinges.length;
		double[][] w = new double[n][], pre = new double[n][];
		LimbTentacleIK.forward(f2, hinges, v, LimbTentacleIK.gripRest(f2, new int[] {2 * n, 0, 0}), w, pre);
		double[][] pose = LimbKinematics.solve(f2, hinges, v);
		double worst = 0;
		for (int j = 0; j < n; j++) {
			double[] q = {pose[j][3], pose[j][4], pose[j][5], pose[j][6]};
			double[] piv = LimbKinematics.pivot(f2, hinges[j]);
			for (int i = 0; i < pts[j].length - (skipClaw && j == n - 1 ? 1 : 0); i++) {
				double[] p = LimbTentacleIK.partPoint(w[j], q, piv, pts[j][i]);
				double[] o = solid.out(p[0], p[1], p[2]);
				worst = Math.max(worst, o == null ? 0 : o[3]);
			}
		}
		return worst;
	}

	static void avoid() {
		int n = 10;
		int[][] hinges = new int[n][];
		for (int j = 0; j < n; j++) {
			hinges[j] = new int[] {1 + 2 * j, 0, 0, 1};
		}
		Random rnd = new Random(1119);
		for (int f2 = 0; f2 < 4; f2++) {
			double[] grip = LimbTentacleIK.gripRest(f2, new int[] {2 * n, 0, 0});
			double[] fw = LimbKinematics.forward(f2);
			// the frame: a part's rest point turned by partPoint is where LimbKinematics#carry puts it
			double[][][] pts = cells(f2, n, 0.0);
			double worst = 0;
			for (int t = 0; t < 10; t++) {
				double[] v = randomPose(rnd, n);
				double[][] w = new double[n][], pre = new double[n][];
				LimbTentacleIK.forward(f2, hinges, v, grip, w, pre);
				double[][] pose = LimbKinematics.solve(f2, hinges, v);
				for (int j = 0; j < n; j++) {
					double[] q = {pose[j][3], pose[j][4], pose[j][5], pose[j][6]};
					for (double[] r : pts[j]) {
						worst = Math.max(worst, dist(LimbTentacleIK.partPoint(w[j], q, LimbKinematics.pivot(f2, hinges[j]), r),
								LimbKinematics.carry(pose, hinges, f2, j, r[0], r[1], r[2])));
					}
				}
			}
			check(worst < 1e-9, "facing " + f2 + ": a part's rest point turned by partPoint = LimbKinematics#carry (worst " + worst + ")");
			// the user's screenshot: a long arm low over the ground, a brace far out - onto the ground 18 ahead (of a reach of
			// 20), pointing down
			LimbTentacleSolid ground = boxes(new double[][] {{-60, -40, -60, 60, -1.5, 60}});
			double[][][] ik = cells(f2, n, 0.4), tried = cells(f2, n, 0.3);
			double[] on = {0.5 + fw[0] * 18, -1.5, 0.5 + fw[2] * 18};
			double[] v = new double[2 * n], plain = new double[2 * n];
			double r = 0, deep = 0, deepPlain = 0;
			for (int c = 0; c < 60; c++) {
				r = LimbTentacleIK.solveTick(f2, hinges, grip, v, on, new double[] {0, -1, 0}, ik, ground);
				LimbTentacleIK.solveTick(f2, hinges, grip, plain, on, new double[] {0, -1, 0});
				deep = Math.max(deep, deepest(f2, hinges, v, tried, ground, true));
				deepPlain = Math.max(deepPlain, deepest(f2, hinges, plain, tried, ground, true));
			}
			check(r < 0.6 && deep < 0.15, String.format("facing %d: a brace onto the ground 18 ahead, 2 down: reached (%.2f < 0.6), no segment point in the ground "
					+ "(deepest %.2f < 0.15; without the steering %.2f)", f2, r, deep, deepPlain));
			// pressed: aimed 2 below the ground (LimbTentacle#BRACE_PRESS) - the claw's centre stays out, the rest too
			double[] press = {on[0], on[1] - 2.0, on[2]};
			double deepClaw = 0;
			deepPlain = 0;
			for (int c = 0; c < 40; c++) {
				LimbTentacleIK.solveTick(f2, hinges, grip, v, press, new double[] {0, -1, 0}, ik, ground);
				LimbTentacleIK.solveTick(f2, hinges, grip, plain, press, new double[] {0, -1, 0});
				deep = Math.max(deep, deepest(f2, hinges, v, tried, ground, true));
				deepClaw = Math.max(deepClaw, deepest(f2, hinges, v, tried, ground, false));
				deepPlain = Math.max(deepPlain, deepest(f2, hinges, plain, tried, ground, true));
			}
			double[] tip = LimbTentacleIK.forward(f2, hinges, v, grip, null, null);
			check(deep < 0.15 && deepClaw < 0.3 && tip[1] < -1.5 + 0.05, String.format("facing %d: pressed 2 into the ground: segments out (%.2f; without the "
					+ "steering %.2f), the claw's centre at most %.2f in (< 0.3), the grip point on / in the ground (%.2f below its top)", f2, deep, deepPlain, deepClaw,
					-1.5 - tip[1]));
			// LIMB-14 L / S: an arm on its hull's top reaching down past the hull's front edge (the hull 5 ahead, down to the ground)
			LimbTentacleSolid hull = boxes(new double[][] {{-60, -40, -60, 60, -6.0, 60}, hullBox(fw, 5.0)});
			double[] down = {0.5 + fw[0] * 6, -5.5, 0.5 + fw[2] * 6};
			// from the stand-by pose (the first third rising 75, the last curling -85: LimbTentacle#standby without its wave)
			v = new double[2 * n];
			int third = (int) Math.round(n * 0.35);
			for (int j = 0; j < n; j++) {
				v[2 * j] = j < third ? 75.0 / third : j >= n - third ? -85.0 / third : 0.0;
			}
			plain = v.clone();
			deep = 0;
			deepPlain = 0;
			for (int c = 0; c < 80; c++) {
				r = LimbTentacleIK.solveTick(f2, hinges, grip, v, down, null, ik, hull);
				LimbTentacleIK.solveTick(f2, hinges, grip, plain, down, null);
				deep = Math.max(deep, deepest(f2, hinges, v, tried, hull, true));
				deepPlain = Math.max(deepPlain, deepest(f2, hinges, plain, tried, hull, true));
			}
			check(r < 0.6 && deep < 0.15, String.format("facing %d: from standing by, down past the own hull's front edge to the ground 6 ahead (1 off its face): reached (%.2f < 0.6), no segment point "
					+ "in the hull or the ground on the way (deepest %.2f < 0.15; without the steering %.2f)", f2, r, deep, deepPlain));
		}
	}

	// ---- LIMB-14c real client L: the arm on its hull's top, a villager on the ground behind the hull ----

	/**
	 * The reach as LimbTentacle#tick drives it (a grab, nothing held): the straight way through a block → over it first
	 * ({@link LimbTentacleWay#overY}, down when within DETOUR_NEAR across); no nearer for a second → back the way it came,
	 * then over. Kinematic: the joints are where the IK asks. Without the way round the arm sticks (the real client: under
	 * the hull, 3.8 short).
	 */
	static void way() {
		int n = 10;
		int[][] hinges = new int[n][];
		for (int j = 0; j < n; j++) {
			hinges[j] = new int[] {1 + 2 * j, 0, 0, 1};
		}
		LimbTentacleWay w0 = new LimbTentacleWay();
		w0.push(new double[] {1, 2});
		w0.push(new double[] {3, 4});
		w0.push(new double[] {5, 6});
		double[] b2 = w0.back(2);
		check(b2 != null && b2[0] == 3 && w0.size() == 1 && w0.back(5)[0] == 1 && w0.size() == 0 && w0.back(1) == null,
				"the way kept: back two gives the older of the two, then the first, then none");
		// real client L: the claw's straight way grazed the hull's top edge 0.1 deep - blocked (the arm is a block thick); 0.4 over
		// it: blocked too; 1.1 and more over it: free
		LimbTentacleSolid cube = boxes(new double[][] {{-1.5, -3.0, -1.5, 1.5, 0.0, 1.5}});
		check(LimbTentacleWay.blocked(cube, new double[] {0, 2.0, -6}, new double[] {0, -1.36, 6}) && LimbTentacleWay.blocked(cube, new double[] {0, 0.4, -6},
				new double[] {0, 0.4, 6}) && !LimbTentacleWay.blocked(cube, new double[] {0, 3.0, -6}, new double[] {0, 0.0, 6})
				&& !LimbTentacleWay.blocked(cube, new double[] {0, 2.0, -6}, new double[] {0, 2.0, 6}),
				"the straight way: grazing the hull's edge 0.1 deep or passing 0.4 over it is blocked, 1.1 and more over it is free");
		// real client L's free arm: on the cube's top pointing north, hinges on cells 1, 3, 5, 7, the claw on 8. A villager 4.5
		// south of it, 5.4 down: out of its reach even with no block anywhere (it got there only through the hull); 4.5 north:
		// in reach - the scene puts it there
		int[][] lh = {{1, 0, 0, 1}, {3, 0, 0, 1}, {5, 0, 0, 1}, {7, 0, 0, 1}};
		double[] lg = LimbTentacleIK.gripRest(2, new int[] {8, 0, 0});
		double[] south = {0.5 - 1.3, 0.5 - 5.4, 0.5 + 4.5}, north = {0.5 + 2.0, 0.5 - 5.4, 0.5 - 4.5};
		double bestS = Double.POSITIVE_INFINITY, bestN = Double.POSITIVE_INFINITY;
		Random lr = new Random(14);
		for (int k = 0; k < 300; k++) {
			double[] vs = new double[8];
			for (int i = 0; i < 8; i++) {
				vs[i] = (lr.nextDouble() * 2 - 1) * (i % 2 == 0 ? 90 : LimbKinematics.YAW_MAX);
			}
			double[] vn = vs.clone();
			double rs = 0, rn = 0;
			for (int c = 0; c < 10; c++) {
				rs = LimbTentacleIK.solve(2, lh, lg, vs, south, null);
				rn = LimbTentacleIK.solve(2, lh, lg, vn, north, null);
			}
			bestS = Math.min(bestS, rs);
			bestN = Math.min(bestN, rn);
		}
		check(bestS > 2.0 && bestN < 0.3, String.format("scene L's top arm (4 hinges, pointing north on the cube's top): the villager 4.5 south out of reach with no "
				+ "block anywhere (%.2f > 2), 4.5 north in reach (%.2f < 0.3)", bestS, bestN));
		for (int f2 = 0; f2 < 4; f2++) {
			double[] grip = LimbTentacleIK.gripRest(f2, new int[] {2 * n, 0, 0});
			double[] fw = LimbKinematics.forward(f2);
			double reach = dist(new double[] {0.5, 0.5, 0.5}, LimbTentacleIK.forward(f2, hinges, new double[2 * n], grip, null, null));
			// the hull: 5 round the base each way across, its top the base's bottom, 8 deep, then a 2 gap to the ground (the
			// cube held up on its arms)
			double[] hb = {0.5 - 5, -8.0, 0.5 - 5, 0.5 + 5, 0.0, 0.5 + 5};
			LimbTentacleSolid solid = boxes(new double[][] {{-60, -40, -60, 60, -10.0, 60}, hb});
			double[][][] ik = cells(f2, n, 0.4), tried = cells(f2, n, 0.3);
			// the villager: on the ground 4 beyond the hull's back edge (behind the base: the stand-by pose leans ahead)
			double[] goal = {0.5 - fw[0] * 9, -9.0, 0.5 - fw[2] * 9};
			String plainEnd = "";
			double[][][] centre = cells(f2, n, 0.0);
			// mode 0: the IK alone; 1: the way round; 2: the way round without the straight way's test (stuck: back, then over)
			for (int mode = 0; mode < 3; mode++) {
				boolean round = mode >= 1, sight = mode == 1;
				// the asked joints (the IK's) and the real ones: they follow at the grab's speed (150 deg/s), and as
				// LimbTentacleClearance#keep a move that takes a segment deeper into a block is put back (its hinges and
				// the ones before); held back, the IK starts from the real joints (LimbTentacle: solveNear)
				double[] v = new double[2 * n];
				int third = (int) Math.round(n * 0.35);
				for (int j = 0; j < n; j++) {
					v[2 * j] = j < third ? 75.0 / third : j >= n - third ? -85.0 / third : 0.0;
				}
				double[] real = v.clone();
				LimbTentacleWay way = new LimbTentacleWay();
				boolean detour = false, back = false, sighted = false, held = false;
				int tries = 0, reached = -1;
				double over = Double.NEGATIVE_INFINITY, deep = 0, deepC = 0, miss = 0;
				for (int c = 0; c < 400 && reached < 0; c++) {
					double[] g = LimbTentacleIK.forward(f2, hinges, real, grip, null, null);
					double[] t = goal.clone();
					if (round && !sighted) {
						sighted = true;
						if (sight && LimbTentacleWay.blocked(solid, g, goal)) {
							detour = true;
							over = LimbTentacleWay.overY(goal, g, reach, 3.0);
						}
					}
					if (back) {
						double[] p = way.back(LimbTentacleWay.BACK_STEP);
						if (p != null) {
							v = p.clone();
						}
						if (way.size() == 0) {
							back = false;
							detour = true;
							over = LimbTentacleWay.overY(goal, g, reach, 3.0 * tries);
							way.forget();
						}
					} else {
						if (detour) {
							if (Math.hypot(t[0] - g[0], t[2] - g[2]) < 2.0) {
								detour = false;
								way.forget();
							} else {
								t[1] = Math.max(t[1] + 3.0, over);
							}
						}
						if (held || round) {
							// LimbTentacle: held back - a few steps from the real joints; a reach - from the real joints too,
							// LimbTentacleWay#ROUNDS steps, no restart
							v = real.clone();
							if (held) {
								LimbTentacleIK.solveNear(f2, hinges, grip, v, t, null, ik, solid);
							} else {
								LimbTentacleIK.solve(f2, hinges, grip, v, t, null, ik, solid, LimbTentacleWay.ROUNDS);
							}
						} else {
							LimbTentacleIK.solveTick(f2, hinges, grip, v, t, null, ik, solid);
						}
						if (round) {
							if (way.stuck(t, dist(g, t), reach) && tries < LimbTentacleWay.TRIES) {
								tries++;
								way.forget();
								if (way.size() > 0) {
									back = true;
								} else {
									detour = true;
									over = LimbTentacleWay.overY(goal, g, reach, 3.0 * tries);
								}
							}
							way.push(real);
						}
					}
					double[] next = real.clone();
					for (int i = 0; i < next.length; i++) {
						next[i] += Math.max(-7.5, Math.min(7.5, v[i] - real[i]));
					}
					double[] was = partDepth(f2, hinges, real, centre, solid), now = partDepth(f2, hinges, next, centre, solid);
					held = false;
					for (int k = n - 1; k >= 0; k--) {
						if (now[k] > was[k] + 0.02) {
							for (int i = 0; i <= 2 * k + 1; i++) {
								next[i] = real[i];
							}
							held = true;
							now = partDepth(f2, hinges, next, centre, solid);
							k = n;
						}
					}
					real = next;
					deep = Math.max(deep, deepest(f2, hinges, real, tried, solid, true));
					deepC = Math.max(deepC, deepest(f2, hinges, real, centre, solid, true));
					double[] gg = LimbTentacleIK.forward(f2, hinges, real, grip, null, null);
					miss = dist(gg, goal);
					if (System.getProperty("way") != null && f2 == 0) {
						System.out.printf("way %d %s tick %d claw %.1f %.1f %.1f aim %.1f %.1f %.1f detour %b back %b held %b kept %d deep %.2f%n", mode, round ? "round" : "plain", c,
								gg[0], gg[1], gg[2], t[0], t[1], t[2], detour, back, held, way.size(), deepest(f2, hinges, real, tried, solid, true));
					}
					if (miss < 0.6 && !detour && !back) {
						reached = c;
					}
				}
				if (!round) {
					plainEnd = String.format("%.2f", miss);
					continue;
				}
				check(reached >= 0 && reached < 300 && deepC < 0.15 && (sight || tries >= 1), String.format("facing %d: from standing by on the hull's top to the ground 4 "
						+ "beyond its back edge%s: reached in %d ticks (< 300, %d ways round%s), no block centre in the hull or the ground on the way (deepest %.2f < 0.15; "
						+ "0.3 off the centres %.2f); the IK alone ends %s off", f2, sight ? "" : ", the straight way untested", reached, tries,
						sight ? "" : " >= 1: back the way it came, then over", deepC, deep, plainEnd));
			}
		}
	}

	/** Each part's points' depths in the boxes, summed (LimbTentacleDepth), the pose {@code v}. */
	static double[] partDepth(int f2, int[][] hinges, double[] v, double[][][] pts, LimbTentacleSolid solid) {
		int n = hinges.length;
		double[][] w = new double[n][], pre = new double[n][];
		LimbTentacleIK.forward(f2, hinges, v, LimbTentacleIK.gripRest(f2, new int[] {2 * n, 0, 0}), w, pre);
		double[][] pose = LimbKinematics.solve(f2, hinges, v);
		double[] out = new double[n];
		for (int j = 0; j < n; j++) {
			double[] q = {pose[j][3], pose[j][4], pose[j][5], pose[j][6]};
			double[] piv = LimbKinematics.pivot(f2, hinges[j]);
			for (double[] r : pts[j]) {
				double[] p = LimbTentacleIK.partPoint(w[j], q, piv, r);
				double[] o = solid.out(p[0], p[1], p[2]);
				out[j] += o == null ? 0 : o[3];
			}
		}
		return out;
	}

	/** The own hull under the base: from 6 behind to {@code ahead} blocks ahead, 0 (the base's bottom) down to the ground. */
	static double[] hullBox(double[] fw, double ahead) {
		double ax = 0.5 + fw[0] * ahead, az = 0.5 + fw[2] * ahead, bx = 0.5 - fw[0] * 6, bz = 0.5 - fw[2] * 6;
		return new double[] {Math.min(ax, bx) - (fw[0] == 0 ? 3 : 0), -6.0, Math.min(az, bz) - (fw[2] == 0 ? 3 : 0), Math.max(ax, bx) + (fw[0] == 0 ? 3 : 0), 0.0,
				Math.max(az, bz) + (fw[2] == 0 ? 3 : 0)};
	}

	static double[] randomPose(Random rnd, int n) {
		double[] v = new double[2 * n];
		for (int j = 0; j < n; j++) {
			v[2 * j] = (rnd.nextDouble() * 2 - 1) * 35.0;
			v[2 * j + 1] = (rnd.nextDouble() * 2 - 1) * LimbKinematics.YAW_MAX;
		}
		return v;
	}

	static double dist(double[] p, double[] q) {
		return Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]));
	}
}
