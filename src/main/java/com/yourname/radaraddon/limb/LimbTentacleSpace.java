package com.yourname.radaraddon.limb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * LIMB-IK2 P1-A (plan 2026-11-23 §3 P1-A): where each tentacle's arm is this tick (server) - its pivots and segment middles
 * where the joints really are, in its block frame (a ship's: its shipyard, shared by every limb on that ship) - so the
 * others on the same ship keep their arms off it (LimbIkPosture#space). Kept {@link #KEEP_TICKS}; nothing saved, nothing
 * sent. Server thread only. Top-level class.
 */
public final class LimbTentacleSpace {
	public static final int KEEP_TICKS = 3;
	/** Other arms' points within this of either arm's first pivot do not count (blocks). */
	public static final double BASE_CLEAR = 3.0;

	private static double sq(double v) {
		return v * v;
	}

	private record Arm(long tick, long ship, double[][] points) {}

	private static final Map<Level, Map<Long, Arm>> ARMS = new WeakHashMap<>();

	private LimbTentacleSpace() {}

	/** Tentacle at {@code base} on ship {@code ship} (0: none) has its arm at {@code local} (relative to the base block's corner). */
	static void publish(Level level, BlockPos base, long ship, double[][] local, long now) {
		double[][] abs = new double[local.length][];
		for (int i = 0; i < local.length; i++) {
			abs[i] = new double[] {base.getX() + local[i][0], base.getY() + local[i][1], base.getZ() + local[i][2]};
		}
		ARMS.computeIfAbsent(level, l -> new java.util.HashMap<>()).put(base.asLong(), new Arm(now, ship, abs));
	}

	/** Forget the tentacle at {@code base} (taken apart / removed). */
	static void forget(Level level, BlockPos base) {
		Map<Long, Arm> m = ARMS.get(level);
		if (m != null) {
			m.remove(base.asLong());
		}
	}

	/**
	 * The other arms' points on the same ship as the tentacle at {@code base}, within {@code range} of it, in its frame
	 * (relative to its block's corner); null when none.
	 */
	static double[][] others(Level level, BlockPos base, long ship, double range, long now) {
		Map<Long, Arm> m = ARMS.get(level);
		if (m == null) {
			return null;
		}
		m.values().removeIf(a -> now - a.tick > KEEP_TICKS || a.tick > now);
		List<double[]> out = new ArrayList<>();
		double bx = base.getX(), by = base.getY(), bz = base.getZ(), r2 = range * range;
		for (Map.Entry<Long, Arm> e : m.entrySet()) {
			if (e.getKey() == base.asLong() || e.getValue().ship != ship) {
				continue;
			}
			double[][] pts = e.getValue().points;
			double[] ob = pts.length == 0 ? null : pts[0];
			for (double[] p : pts) {
				double x = p[0] - bx, y = p[1] - by, z = p[2] - bz;
				// arms side by side on a hull start next to each other: nothing within BASE_CLEAR of either base counts
				// (container L / V: arms one block apart on a cube were pushed off each other from the base and never gripped)
				if (x * x + y * y + z * z <= r2 && x * x + y * y + z * z > BASE_CLEAR * BASE_CLEAR
						&& (ob == null || sq(p[0] - ob[0]) + sq(p[1] - ob[1]) + sq(p[2] - ob[2]) > BASE_CLEAR * BASE_CLEAR)) {
					out.add(new double[] {x, y, z});
				}
			}
		}
		return out.isEmpty() ? null : out.toArray(new double[0][]);
	}

	/** An arm's samples (pivots 1.., segment middles) from its pivots {@code w} (as LimbTentacleIK#forward gives them). */
	static double[][] samples(double[][] w) {
		int n = w.length;
		double[][] p = new double[Math.max(0, 2 * n - 1)][];
		int c = 0;
		for (int k = 0; k < n; k++) {
			p[c++] = w[k];
			if (k + 1 < n) {
				p[c++] = new double[] {(w[k][0] + w[k + 1][0]) * 0.5, (w[k][1] + w[k + 1][1]) * 0.5, (w[k][2] + w[k + 1][2]) * 0.5};
			}
		}
		return p;
	}
}
