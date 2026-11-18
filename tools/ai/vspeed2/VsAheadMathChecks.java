import com.yourname.radaraddon.vs2.VsAheadMath;

import java.util.HashSet;
import java.util.Set;

/** VSPEED-2 offline checks of the part without the game (run by tools/ai/test_vspeed2_ahead.py). */
public final class VsAheadMathChecks {
	static int pass, fail;

	static void check(boolean ok, String what) {
		if (ok) pass++;
		else fail++;
		System.out.println((ok ? "PASS " : "FAIL ") + what);
	}

	/** Every column the box (no padding) touches while it moves for `seconds`, by brute force in steps of 2 cm. */
	static Set<Long> swept(double minX, double minZ, double maxX, double maxZ, double vx, double vz, double seconds) {
		Set<Long> out = new HashSet<>();
		double speed = Math.hypot(vx, vz);
		int steps = (int) Math.ceil(speed * seconds / 0.02) + 1;
		for (int s = 0; s <= steps; s++) {
			double t = seconds * s / steps, ox = vx * t, oz = vz * t;
			for (int cx = (int) Math.floor(minX + ox) >> 4; cx <= (int) Math.floor(maxX + ox) >> 4; cx++)
				for (int cz = (int) Math.floor(minZ + oz) >> 4; cz <= (int) Math.floor(maxZ + oz) >> 4; cz++) out.add(VsAheadMath.key(cx, cz));
		}
		return out;
	}

	/** The lane VSPEED-1 tried first and that failed in the game: the columns under the hull's middle line only. */
	static int middleOnly(double minX, double minZ, double maxX, double maxZ, double vx, double vz, double seconds, long[] out) {
		double speed = Math.hypot(vx, vz), mx = 0.5 * (minX + maxX), mz = 0.5 * (minZ + maxZ);
		int n = 0;
		for (double d = 0; d <= speed * seconds && n < out.length; d += 4) {
			long k = VsAheadMath.key((int) Math.floor(mx + vx / speed * d) >> 4, (int) Math.floor(mz + vz / speed * d) >> 4);
			if (n == 0 || out[n - 1] != k) out[n++] = k;
		}
		return n;
	}

	static boolean covers(long[] lane, int n, Set<Long> need) {
		Set<Long> have = new HashSet<>();
		for (int i = 0; i < n; i++) have.add(lane[i]);
		return have.containsAll(need);
	}

	public static void main(String[] args) {
		long[] lane = new long[4096];
		// the bench's ship: 5 x 3 x 3, its side on the chunk border z = -32, flying +x at 250 m/s
		double[] box = {104, -32.0, 109, -29.0};
		int n = VsAheadMath.lane(box[0], box[1], box[2], box[3], 250, 0, 4, 64, 1600, 6, lane);
		Set<Long> need = swept(box[0], box[1], box[2], box[3], 250, 0, 4);
		check(covers(lane, n, need), "the lane holds every column the hull touches in 4 s at 250 m/s (" + n + " columns for " + need.size() + " touched)");
		boolean both = false, beyond = false;
		for (int i = 0; i < n; i++) {
			if (VsAheadMath.keyZ(lane[i]) == -2) both = true;
			if (VsAheadMath.keyZ(lane[i]) == -3) beyond = true;
		}
		check(both && beyond, "a hull whose side lies on a chunk border has the row beyond the border in its lane as well (the padding)");
		int m = middleOnly(box[0] , box[1] - 1.5, box[2], box[3] - 1.5, 250, 0, 4, new long[4096]);
		long[] bad = new long[4096];
		m = middleOnly(box[0], box[1] - 1.5, box[2], box[3] - 1.5, 250, 0, 4, bad);
		check(!covers(bad, m, swept(box[0], box[1] - 1.5, box[2], box[3] - 1.5, 250, 0, 4)), "the check has teeth: a lane of the middle line alone (what failed in the game) does not pass it for a hull astride a border");
		// any heading, any size
		boolean all = true;
		java.util.Random r = new java.util.Random(7);
		for (int i = 0; i < 400 && all; i++) {
			double x = r.nextDouble() * 4000 - 2000, z = r.nextDouble() * 4000 - 2000, w = 1 + r.nextDouble() * 120, l = 1 + r.nextDouble() * 300;
			double a = r.nextDouble() * Math.PI * 2, v = 24 + r.nextDouble() * 380, secs = 0.5 + r.nextDouble() * 4;
			double vx = Math.cos(a) * v, vz = Math.sin(a) * v;
			if (v * secs > 1600) continue;
			n = VsAheadMath.lane(x, z, x + l, z + w, vx, vz, secs, 64, 1600, 6, lane);
			all = n < lane.length && covers(lane, n, swept(x, z, x + l, z + w, vx, vz, secs));
			Set<Long> once = new HashSet<>();
			for (int k = 0; k < n; k++) all &= once.add(lane[k]);
			if (!all) System.out.println("  at " + x + " " + z + " size " + l + " x " + w + " heading " + a + " speed " + v + " for " + secs + " s: " + n + " columns");
		}
		check(all, "400 hulls of any size and heading: every column touched is in the lane, none twice");
		// the nearest first: the hull's own columns lead, and the way ahead is kept between its bounds
		n = VsAheadMath.lane(0.5, 0.5, 4.5, 2.5, 100, 0, 4, 64, 1600, 0, lane);
		check(n > 0 && lane[0] == VsAheadMath.key(0, 0) && VsAheadMath.keyX(lane[n - 1]) == (int) Math.floor(4.5 + 400) >> 4, "the hull's own column first, the farthest last");
		boolean ordered = true;
		for (int i = 1; i < n; i++) ordered &= VsAheadMath.keyX(lane[i]) >= VsAheadMath.keyX(lane[i - 1]);
		check(ordered, "along the heading the columns come in order");
		n = VsAheadMath.lane(0.5, 0.5, 4.5, 2.5, 1, 0, 4, 64, 1600, 0, lane);
		check(VsAheadMath.keyX(lane[n - 1]) == (int) Math.floor(4.5 + 64) >> 4, "a slow hull still gets the least way ahead (64)");
		n = VsAheadMath.lane(0.5, 0.5, 4.5, 2.5, 1000, 0, 10, 64, 1600, 0, lane);
		check(VsAheadMath.keyX(lane[n - 1]) == (int) Math.floor(4.5 + 1600) >> 4, "and never more than the most (1600)");
		n = VsAheadMath.lane(0.5, 0.5, 4.5, 2.5, 0, 0, 4, 64, 1600, 0, lane);
		check(n == 1 && lane[0] == VsAheadMath.key(0, 0), "a hull that stands still: its own columns");
		n = VsAheadMath.lane(100.5, 100.5, 104.5, 102.5, 0, 0, 0, 0, 0, 32, lane);
		check(n == 25, "a hull stopped dead with 32 blocks about it: the 5 x 5 columns round it (" + n + ")");
		long[] small = new long[5];
		check(VsAheadMath.lane(0, 0, 300, 50, 250, 0, 4, 64, 1600, 6, small) == 5, "no more columns than there is room for");
		check(VsAheadMath.keyX(VsAheadMath.key(-3, 7)) == -3 && VsAheadMath.keyZ(VsAheadMath.key(-3, 7)) == 7 && VsAheadMath.keyZ(VsAheadMath.key(5, -9)) == -9, "a column's key gives its x and z back, negative ones too");
		// the sections a hull can come to
		check(VsAheadMath.lowestSection(200, 0, 4, 24, -4) == 11, "level flight at 200 with 24 to spare: from section 11");
		check(VsAheadMath.lowestSection(200, -20, 4, 24, -4) == 6, "sinking 20 m/s for 4 s: from section 6");
		check(VsAheadMath.lowestSection(200, 30, 4, 24, -4) == 11, "rising does not raise it");
		check(VsAheadMath.lowestSection(-50, -40, 4, 24, -4) == -4, "never under the world's floor");
		check(VsAheadMath.firstEmptySection(63, 16) == 5 && VsAheadMath.firstEmptySection(64, 15) == 5 && VsAheadMath.firstEmptySection(64, 16) == 6, "the first section wholly over a ground and its margin");
		System.out.println("VSPEED2_MATH pass=" + pass + " fail=" + fail);
		if (fail > 0) System.exit(1);
	}
}
