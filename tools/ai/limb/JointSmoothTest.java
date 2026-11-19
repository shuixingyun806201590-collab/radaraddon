import com.yourname.radaraddon.limb.LimbJointSmooth;
import java.util.Locale;

/**
 * LIMB-14 offline: the tentacle's joint follower (LimbJointSmooth). Run: javac -d out -sourcepath src/main/java
 * tools/ai/limb/JointSmoothTest.java; java -cp out JointSmoothTest.
 */
public final class JointSmoothTest {
	private static int pass, fail;

	private static void check(boolean ok, String what) {
		if (ok) {
			pass++;
		} else {
			fail++;
			System.out.println("FAIL " + what);
		}
	}

	public static void main(String[] args) {
		int n = 10;
		double speed = 150.0;
		// a 90-degree step on every joint
		LimbJointSmooth s = new LimbJointSmooth();
		s.reset(new double[n]);
		double[] to = new double[n];
		java.util.Arrays.fill(to, 90.0);
		double maxStep = 0, over = 0, first = 0;
		double[] prev = new double[n];
		int[] reach = new int[n];
		java.util.Arrays.fill(reach, -1);
		double[] at = null;
		for (int t = 1; t <= 200; t++) {
			at = s.step(to, speed);
			for (int i = 0; i < n; i++) {
				maxStep = Math.max(maxStep, Math.abs(at[i] - prev[i]));
				over = Math.max(over, at[i] - 90.0);
				if (reach[i] < 0 && Math.abs(at[i] - 90.0) < 0.5) {
					reach[i] = t;
				}
			}
			if (t == 1) {
				first = at[0];
			}
			prev = at.clone();
		}
		check(over <= 1.0e-9, String.format(Locale.ROOT, "no overshoot (most past %.4f deg)", over));
		check(maxStep <= speed * LimbJointSmooth.DT + 1.0e-9, String.format(Locale.ROOT, "never past the speed (%.2f deg a tick, cap %.2f)", maxStep, speed * LimbJointSmooth.DT));
		check(first < 0.6 * speed * LimbJointSmooth.DT, String.format(Locale.ROOT, "eases out of rest: the first tick turns %.2f deg (a full-speed tick %.2f)", first, speed * LimbJointSmooth.DT));
		check(reach[0] > 0 && reach[n - 1] > reach[0], "the tip settles later than the base (" + reach[0] + " / " + reach[n - 1] + " ticks)");
		check(reach[n - 1] > 0 && reach[n - 1] < 60, "all on the target within 3 s (" + reach[n - 1] + " ticks)");
		check(Math.abs(at[0] - 90.0) < 1.0e-6 && Math.abs(at[n - 1] - 90.0) < 1.0e-6, "rests exactly on the target");
		// speed rises then falls smoothly: no jump in the per-tick step bigger than an eased change
		LimbJointSmooth s2 = new LimbJointSmooth();
		s2.reset(new double[] {0.0});
		double last = 0, lastStep = 0, worstJerk = 0;
		for (int t = 0; t < 80; t++) {
			double[] a = s2.step(new double[] {60.0}, speed);
			double step = a[0] - last;
			worstJerk = Math.max(worstJerk, Math.abs(step - lastStep));
			lastStep = step;
			last = a[0];
		}
		check(worstJerk < 0.75 * speed * LimbJointSmooth.DT, String.format(Locale.ROOT, "no sudden start or stop (biggest change of the step %.2f deg)", worstJerk));
		// a pinned joint (a limit) stays there at rest
		LimbJointSmooth s3 = new LimbJointSmooth();
		s3.reset(new double[] {0.0, 0.0});
		for (int t = 0; t < 10; t++) {
			s3.step(new double[] {100.0, 100.0}, speed);
		}
		s3.pin(1, 20.0);
		double[] p = s3.step(new double[] {100.0, 20.0}, speed);
		check(Math.abs(p[1] - 20.0) < 1.0e-9 && Math.abs(s3.speed(1)) < 1.0e-9, "a pinned joint held toward a target there stays still");
		// a target that keeps moving (the IK each tick): the joint tracks it with a steady lag, never stalls
		LimbJointSmooth s4 = new LimbJointSmooth();
		s4.reset(new double[] {0.0});
		double stalls = 0, prevA = 0;
		for (int t = 1; t <= 60; t++) {
			double target = 2.0 * t;   // 40 deg/s
			double[] a = s4.step(new double[] {target}, speed);
			if (t > 5 && a[0] - prevA < 1.0e-6) {
				stalls++;
			}
			prevA = a[0];
		}
		check(stalls == 0, "a moving target is followed every tick (stalls " + stalls + ")");
		// a late packet: the same target twice - the joint keeps easing toward it, no stop-and-go
		LimbJointSmooth s5 = new LimbJointSmooth();
		s5.reset(new double[] {0.0});
		double[] seq = {2, 4, 6, 6, 10, 12, 14, 14, 18, 20};
		double prevB = 0;
		int stops = 0;
		for (int t = 0; t < seq.length; t++) {
			double[] a = s5.step(new double[] {seq[t]}, speed);
			if (t > 0 && a[0] - prevB < 1.0e-6) {
				stops++;
			}
			prevB = a[0];
		}
		check(stops == 0, "a repeated (late) target does not stop the joint (stops " + stops + ")");
		System.out.println("joint smooth: " + pass + "/" + (pass + fail) + " checks passed");
		if (fail > 0) {
			System.exit(1);
		}
	}
}
