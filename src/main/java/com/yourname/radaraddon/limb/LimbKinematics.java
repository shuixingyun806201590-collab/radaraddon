package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crane.rig.CraneRigMath;

/**
 * LIMB-1 / LIMB-2 forward kinematics of one limb (hinges in a row along the base's horizontal facing).
 * <ul>
 *   <li>Frame: f = the base's facing (the limb points that way at rest), u = up, s = f × u = the limb's right.</li>
 *   <li>Hinge j ({k0, a0, b0, n}, {@link LimbChain#hinges}): an n x n x n cube; its pivot P<sub>j</sub> is the cube's
 *       centre (a grid corner for an even n). It turns its segment against the one before it: yaw about that segment's
 *       up (positive = right, small: ±{@link #YAW_MAX}), then pitch about its right axis (positive = the tip goes up,
 *       ±{@link #PITCH_MAX}). Q<sub>j</sub> = Q<sub>j−1</sub> · R(u, −yaw<sub>j</sub>) · R(s, pitch<sub>j</sub>),
 *       Q<sub>−1</sub> = identity (segment 0 is fixed to the base).</li>
 *   <li>Pivots: the first stays where it was built; each next one is carried by the segment before it,
 *       W<sub>j</sub> = W<sub>j−1</sub> + Q<sub>j−1</sub>·(P<sub>j</sub> − P<sub>j−1</sub>).</li>
 *   <li>A part entity turns its blocks about the centre of its anchor block (CranePartEntity.setPose: anchor = that
 *       centre − 0.5). The anchor block A<sub>j</sub> ({@link #anchorCell}) is the cube cell whose centre is the pivot
 *       (odd n) or half a cell below it on every axis (even n); entity anchor = W<sub>j</sub> − 0.5 +
 *       Q<sub>j</sub>·(A<sub>j</sub> + 0.5 − P<sub>j</sub>), relative to the base block's corner. For a 1x1 hinge that
 *       is the LIMB-1 rule, anchor = pivot − 0.5.</li>
 * </ul>
 * Plain doubles (CraneRigMath, quaternions {w, x, y, z}), no game classes: the offline test runs exactly this. A pose row
 * is {anchor x, y, z, q w, x, y, z} (no nested type: tick data, AGENTS.md). Top-level class.
 */
public final class LimbKinematics {
	/** Joint limits (degrees): bend up / down, small sideways. */
	public static final double PITCH_MAX = 90.0, YAW_MAX = 20.0;
	/**
	 * R3e (user 11-17 「那就尝试额外做一个关节方块」): the wide-angle joint ({@code limb_joint_wide}) pitches this far - a leg's
	 * last joint folding its foot link back under the body (the reference picture's arched leg). R3h (user 11-18 「我要求改成130度
	 * 无非就是让玩家自己正放反放铰链」): one way only, 0..130 - which way the player sets by how the block is placed
	 * ({@link LimbBend}: hinge[4] {@link #WIDE_DOWN} / {@link #WIDE_UP}; R3e had ±150).
	 */
	public static final double PITCH_WIDE = 130.0;
	/** R3h: hinge[4] - 0 a plain hinge (±PITCH_MAX), a wide-angle joint bending down (−PITCH_WIDE..0; R3e's saved 1) or up (0..PITCH_WIDE). */
	public static final int WIDE_DOWN = 1, WIDE_UP = 2;

	/** R3h: hinge[4] of this hinge row (0 when none). */
	public static int wide(int[] hinge) {
		return hinge != null && hinge.length > 4 ? hinge[4] : 0;
	}

	/** A hinge's pitch limit either way at most (degrees): {@link #PITCH_WIDE} for a wide-angle joint (hinge[4] != 0), else {@link #PITCH_MAX}. */
	public static double pitchLimit(int[] hinge) {
		return wide(hinge) != 0 ? PITCH_WIDE : PITCH_MAX;
	}

	/** R3h: a hinge's lowest pitch (degrees): a wide-angle joint bending up stops at 0, one bending down at −PITCH_WIDE. */
	public static double pitchMin(int[] hinge) {
		int w = wide(hinge);
		return w == WIDE_UP ? 0.0 : w != 0 ? -PITCH_WIDE : -PITCH_MAX;
	}

	/** R3h: a hinge's highest pitch (degrees): a wide-angle joint bending down stops at 0, one bending up at PITCH_WIDE. */
	public static double pitchMax(int[] hinge) {
		int w = wide(hinge);
		return w == WIDE_UP ? PITCH_WIDE : w != 0 ? 0.0 : PITCH_MAX;
	}

	private LimbKinematics() {}

    /** Row 0 slot 6 carries the base's float yaw in the runtime geometry (slot 5 is slide mm).
     * Assembly anchors and hinge limits are always in the original, cardinal build frame. */
    public static float validMount(float deg) {
        return Float.isFinite(deg) ? Math.max(-180f, Math.min(180f, deg)) : 0f;
    }

    public static int[][] mounted(int[][] rows, float deg) {
        deg = validMount(deg);
        if (rows.length == 0 || mountYaw(rows) == deg) return rows;
        int[][] out = rows.clone();
        out[0] = java.util.Arrays.copyOf(rows[0], 7);
        out[0][6] = Float.floatToIntBits(deg);
        return out;
    }

    public static float mountYaw(int[][] h) {
        return h.length == 0 || h[0].length < 7 ? 0 : validMount(Float.intBitsToFloat(h[0][6]));
    }

    /** Like joint yaw, positive angles turn toward the limb's right. */
    public static double[] rotateYaw(double[] v, double deg) {
        double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
        return new double[]{c*v[0] - s*v[2], v[1], s*v[0] + c*v[2]};
    }

    /** Rotate a base-local position around the centre of the base, never around the first joint. */
    public static double[] mountedPoint(double[] p, double deg) {
        if (deg == 0) return p;
        double r = Math.toRadians(deg), c = Math.cos(r), s = Math.sin(r);
        double x = p[0] - .5, z = p[2] - .5;
        return new double[]{.5 + c*x - s*z, p[1], .5 + s*x + c*z};
    }

    static double[] root(int facing, int[][] h) {
        return mountedPoint(pivot(facing, h[0]), mountYaw(h));
    }

	/** Unit vector of a horizontal facing by its 2D data value (0 south +z, 1 west −x, 2 north −z, 3 east +x). */
	public static double[] forward(int facing2d) {
		return switch (Math.floorMod(facing2d, 4)) {
			case 0 -> new double[] {0.0, 0.0, 1.0};
			case 1 -> new double[] {-1.0, 0.0, 0.0};
			case 2 -> new double[] {0.0, 0.0, -1.0};
			default -> new double[] {1.0, 0.0, 0.0};
		};
	}

	/** The limb's right: f × up. */
	public static double[] right(int facing2d) {
		double[] f = forward(facing2d);
		return new double[] {-f[2], 0.0, f[0]};
	}

	/** 1x1 hinges at these distances from the base (LIMB-1). */
	public static int[][] lineHinges(int[] joints) {
		int[][] h = new int[joints.length][];
		for (int j = 0; j < joints.length; j++) {
			h[j] = new int[] {joints[j], 0, 0, 1};
		}
		return h;
	}

	public static double offset(int[] row) {
		return row.length>5 ? row[5]*0.001 : 0;
	}

	public static double[] pivot(int facing2d, int[] hinge) {
		return pivot(facing2d,hinge,offset(hinge));
	}

	private static double[] pivot(int facing2d, int[] hinge,double slide) {
		double[] f = forward(facing2d), s = right(facing2d);
		double half = (hinge[3] - 1) / 2.0;
		double k = hinge[0] + half + slide, a = hinge[1] + half, b = hinge[2] + half;
		return new double[] {0.5 + f[0] * k + s[0] * a, 0.5 + b, 0.5 + f[2] * k + s[2] * a};
	}

	/** The part's anchor block relative to the base block (its centre is the pivot, or half a cell below on each axis). */
	public static int[] anchorCell(int facing2d, int[] hinge) {
		double[] p = pivot(facing2d, hinge,0);
		return new int[] {(int) Math.floor(p[0] - 0.5 + 1.0e-9), (int) Math.floor(p[1] - 0.5 + 1.0e-9), (int) Math.floor(p[2] - 0.5 + 1.0e-9)};
	}

	/** LIMB-1 form: 1x1 hinges at {@code joints}. */
	public static double[][] solve(int facing2d, int[] joints, double[] values) {
		return solve(facing2d, lineHinges(joints), values);
	}

	/**
	 * Poses of the moving segments: {@code values[2j]} = hinge j's pitch, {@code values[2j + 1]} = its yaw (degrees;
	 * clamped to the limits; missing = 0).
	 */
	public static double[][] solve(int facing2d, int[][] hinges, double[] values) {
		double[] s = right(facing2d);
		double[][] out = new double[hinges.length][];
		double mount = mountYaw(hinges);
		double[] q = mount == 0 ? CraneRigMath.IDENTITY.clone() : CraneRigMath.axisAngle(0, 1, 0, -mount);
		double[] w = null, prev = null;
		for (int j = 0; j < hinges.length; j++) {
			double[] p = pivot(facing2d, hinges[j]);
			if (j == 0) {
				w = mountedPoint(p.clone(), mount);
			} else {
				double[] d = CraneRigMath.rotate(q, p[0] - prev[0], p[1] - prev[1], p[2] - prev[2]);
				w[0] += d[0];
				w[1] += d[1];
				w[2] += d[2];
			}
			prev = p;
			double pitch = clamp(value(values, 2 * j), pitchMin(hinges[j]), pitchMax(hinges[j])), yaw = clamp(value(values, 2 * j + 1), YAW_MAX);
			q = CraneRigMath.normalize(CraneRigMath.mul(q, CraneRigMath.mul(CraneRigMath.axisAngle(0.0, 1.0, 0.0, -yaw),
					CraneRigMath.axisAngle(s[0], s[1], s[2], pitch))));
			int[] a = anchorCell(facing2d, hinges[j]);
			// Move the pivot in the parent's frame; the child's anchor remains fixed relative to its own pivot.
			double[] original=offset(hinges[j])==0?p:pivot(facing2d,hinges[j],0);
			double[] o = CraneRigMath.rotate(q, a[0] + 0.5 - original[0], a[1] + 0.5 - original[1], a[2] + 0.5 - original[2]);
			out[j] = new double[] {w[0] - 0.5 + o[0], w[1] - 0.5 + o[1], w[2] - 0.5 + o[2], q[0], q[1], q[2], q[3]};
		}
		return out;
	}

	/** Rest poses (every joint at 0): each part where it was built, not turned. */
	public static double[][] rest(int facing2d, int[] joints) {
		return solve(facing2d, joints, new double[0]);
	}

	public static double[][] rest(int facing2d, int[][] hinges) {
		return solve(facing2d, mounted(hinges, 0), new double[0]);
	}

	/** LIMB-1 form of {@link #carry(double[][], int[][], int, int, double, double, double)}. */
	public static double[] carry(double[][] pose, int[] joints, int facing2d, int j, double rx, double ry, double rz) {
		return carry(pose, lineHinges(joints), facing2d, j, rx, ry, rz);
	}

	/**
	 * Where a point of segment j's rest frame (relative to the base block corner) is in pose {@code pose}: turned about
	 * its anchor block's centre, as the part entity draws and collides it.
	 */
	public static double[] carry(double[][] pose, int[][] hinges, int facing2d, int j, double rx, double ry, double rz) {
		int[] a = anchorCell(facing2d, hinges[j]);
		double[] q = {pose[j][3], pose[j][4], pose[j][5], pose[j][6]};
		double[] v = CraneRigMath.rotate(q, rx - a[0] - 0.5, ry - a[1] - 0.5, rz - a[2] - 0.5);
		return new double[] {pose[j][0] + 0.5 + v[0], pose[j][1] + 0.5 + v[1], pose[j][2] + 0.5 + v[2]};
	}

	static double value(double[] v, int i) {
		return v != null && i < v.length && Double.isFinite(v[i]) ? v[i] : 0.0;
	}

	/** R3h: {@code v} within [lo, hi]. */
	public static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	static double clamp(double v, double lim) {
		return Math.max(-lim, Math.min(lim, v));
	}
}
