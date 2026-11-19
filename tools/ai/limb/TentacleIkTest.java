import com.yourname.radaraddon.limb.LimbKinematics;
import com.yourname.radaraddon.limb.LimbTentacleIK;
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
		System.out.println("tentacle ik: " + pass + "/" + (pass + fail) + " checks passed");
		System.exit(fail == 0 ? 0 : 1);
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
