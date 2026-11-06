package com.yourname.radaraddon.crane.rig;

import com.yourname.radaraddon.crane.TelescopicBoomMath;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * RIG-4 (PL-013 flat crane): where to look before parts move one step, and which joints to stall. Pure (no game classes),
 * offline-tested (tools/ai/test_crane_rig_probe.py).
 * <p>
 * Faces, not travel (RIG-4 review 1): a block moves from its centre now to its centre at the next pose (a slide or a
 * hook translates, a luff turns, so off-axis blocks travel obliquely). With c = R^T u (u = travel, R = next rotation),
 * every local axis k with |c_k| &gt; {@link #FACE_MIN} gives a face n = sign(c_k) e_k; the face leads when the part has
 * no block at b + n; a leading face is sampled at the next pose, {@link TelescopicBoomMath#PROBE} out from the centre
 * along n, on the 3x3 grid {@link TelescopicBoomMath#FACE_SAMPLES} spanned by the two other local axes - the old
 * boom / hoist probe point for point when u lies along a local axis. Positions are in the base's block-centre frame
 * (CraneRigKinematics). Top-level class.
 */
public final class CraneRigProbeMath {

	/** Most leading faces sampled per probe (the old BOOM_PROBES). */
	public static final int PROBE_BLOCKS = 1024;
	/** A local axis whose share of the travel is above this has its face probed. */
	public static final double FACE_MIN = 0.25;

	private CraneRigProbeMath() {}

	/**
	 * Samples of one part between two poses: for every leading face (at most {@code budget[0]} more; decremented), the 9
	 * face samples at the next pose into {@code nextOut}, and the same points moved back by the block's travel into
	 * {@code nowOut} (ray starts). {@code blocks}: the part's cells relative to its pivot; {@code cells}: the same packed
	 * (CraneRigLayout.pack).
	 */
	public static void samples(int[][] blocks, Set<Long> cells, CraneRigKinematics.Pose now, CraneRigKinematics.Pose next,
			List<double[]> nextOut, List<double[]> nowOut, int[] budget) {
		for (int[] b : blocks) {
			double[] c0 = CraneRigKinematics.point(now, b[0], b[1], b[2]);
			double[] c1 = CraneRigKinematics.point(next, b[0], b[1], b[2]);
			double dx = c1[0] - c0[0], dy = c1[1] - c0[1], dz = c1[2] - c0[2];
			double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (len < 1.0e-6) {
				continue;
			}
			double[] c = CraneRigMath.unrotate(next.q, dx / len, dy / len, dz / len);
			for (int k = 0; k < 3; k++) {
				if (Math.abs(c[k]) <= FACE_MIN) {
					continue;
				}
				if (budget[0] <= 0) {
					return;
				}
				int sgn = c[k] > 0.0 ? 1 : -1;
				int[] n = {k == 0 ? sgn : 0, k == 1 ? sgn : 0, k == 2 ? sgn : 0};
				if (cells.contains(CraneRigLayout.pack(b[0] + n[0], b[1] + n[1], b[2] + n[2]))) {
					continue;
				}
				budget[0]--;
				int ea = (k + 1) % 3, eb = (k + 2) % 3;
				for (double[] s : TelescopicBoomMath.FACE_SAMPLES) {
					double[] l = {b[0] + n[0] * TelescopicBoomMath.PROBE, b[1] + n[1] * TelescopicBoomMath.PROBE,
							b[2] + n[2] * TelescopicBoomMath.PROBE};
					l[ea] += s[0];
					l[eb] += s[1];
					double[] w = CraneRigKinematics.point(next, l[0], l[1], l[2]);
					nextOut.add(w);
					nowOut.add(new double[] {w[0] - dx, w[1] - dy, w[2] - dz});
				}
			}
		}
	}

	/** Row i and every row hanging from it (rows listed parents first, as CraneRigLayout does). */
	public static Set<Integer> subtree(int[] parents, int i) {
		Set<Integer> out = new LinkedHashSet<>();
		out.add(i);
		for (int j = i + 1; j < parents.length; j++) {
			if (out.contains(parents[j])) {
				out.add(j);
			}
		}
		return out;
	}

	/** Is the way clear for joint i from joint values {@code from} to {@code to} (which differ in v[i] only)? */
	public interface Blocker {
		boolean blocked(int i, double[] from, double[] to);
	}

	/**
	 * Which joints to stall this step (RIG-4 review 2): rows in order (parents first); each joint that grows this step
	 * ({@code (nexts[i] - values[i]) * dirs[i] > 0}, dirs 0 = never probed) is probed from the values so far - joints
	 * already let through at their next value, the rest at their current one - to the same with v[i] at its next value.
	 * A blocked joint is stalled and stays out of the accumulated values; the others go in, so two joints that only
	 * collide together stall the second.
	 */
	/** GAN-1: a grow direction meaning "whichever way the joint moves" (a trolley). */
	public static final int BOTH = 2;

	/**
	 * GAN-1: the direction joint i is probed in this step: {@code grow} as given (+1 / -1 / 0), or for {@link #BOTH} the
	 * way it moves ({@code next - value}; 0 standing still); a stalled one the way it was stopped ({@code stallDir}, the
	 * re-check) - unless it now moves the other way, which is probed like any move (review 3: a trolley stopped ahead
	 * and driven back must not walk into what is behind it unprobed).
	 */
	public static int probeDir(int grow, boolean stalled, int stallDir, double value, double next) {
		if (grow != BOTH) {
			return grow;
		}
		int m = (int) Math.signum(next - value);
		if (!stalled) {
			return m;
		}
		return m != 0 && m != stallDir ? m : stallDir;
	}

	/**
	 * GAN-2: may a gantry moving {@code dir} travel to {@code next} (blocks from where it was assembled) with {@code rails}
	 * heavy rail cells in a row ahead of its base and a near foot {@code foot} cells long: the foot's front cell stays over
	 * the rail. Back toward the base (dir &lt;= 0) always (review 6).
	 */
	public static boolean railAllows(int dir, double next, int rails, int foot) {
		return dir <= 0 || next <= rails - foot + 1.0e-9;
	}

	public static boolean[] plan(double[] values, double[] nexts, int[] dirs, Blocker blocker) {
		boolean[] stall = new boolean[values.length];
		double[] acc = values.clone();
		for (int i = 0; i < values.length; i++) {
			if (dirs[i] == 0 || (nexts[i] - values[i]) * dirs[i] <= 0.0) {
				continue;
			}
			double[] to = acc.clone();
			to[i] = nexts[i];
			if (blocker.blocked(i, acc, to)) {
				stall[i] = true;
			} else {
				acc[i] = nexts[i];
			}
		}
		return stall;
	}
}
