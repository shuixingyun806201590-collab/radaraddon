package com.yourname.radaraddon.limb;

/**
 * LIMB-3: a limb used as a leg. Its first two hinges are hip and knee; the foot is the tip cell of the last segment (the
 * farthest cell along the limb, nearest the line through the last hinge's pivot), a ball of radius {@link #RADIUS} at
 * that cell's centre. The leg swings in the vertical plane of its facing (x along the facing, y up; the hinges' sideways
 * offsets do not change under pitch): thigh = hip pivot → knee pivot (length {@link #l1}, rest angle {@link #rest1}),
 * shank = knee pivot → foot (length {@link #l2}, rest angle {@link #rest2}); built hinges of different sizes put the pivots
 * at different heights, so the rest angles are not always 0. Joints past the knee stay straight (0).
 * <p>
 * Pure (no game classes). Top-level class.
 */
public final class LimbLeg {
	public static final double RADIUS = 0.5;
	/** Segment lengths (blocks) and rest angles (radians, + up) in the leg's plane. */
	public final double l1, l2, rest1, rest2;
	/** Rest foot centre, relative to the base block's corner. */
	public final double[] foot;
	/** Rest hip pivot, relative to the base block's corner. */
	public final double[] hip;

	public LimbLeg(double l1, double l2, double rest1, double rest2, double[] hip, double[] foot) {
		this.l1 = l1;
		this.l2 = l2;
		this.rest1 = rest1;
		this.rest2 = rest2;
		this.hip = hip.clone();
		this.foot = foot.clone();
	}

	/** The leg of a limb facing {@code facing2d} with these hinges and foot cell {k, a, b}; null = not a leg (under 2 hinges). */
	public static LimbLeg of(int facing2d, int[][] hinges, int[] footCell) {
		if (hinges == null || hinges.length < 2 || footCell == null || footCell.length < 3) {
			return null;
		}
		double[] f = LimbKinematics.forward(facing2d), s = LimbKinematics.right(facing2d);
		double[] p0 = LimbKinematics.pivot(facing2d, hinges[0]), p1 = LimbKinematics.pivot(facing2d, hinges[1]);
		double[] ft = {0.5 + f[0] * footCell[0] + s[0] * footCell[1], 0.5 + footCell[2], 0.5 + f[2] * footCell[0] + s[2] * footCell[1]};
		double x1 = along(f, p0, p1), y1 = p1[1] - p0[1], x2 = along(f, p1, ft), y2 = ft[1] - p1[1];
		double l1 = Math.hypot(x1, y1), l2 = Math.hypot(x2, y2);
		if (!(l1 > 0.25 && l2 > 0.25)) {
			return null;
		}
		return new LimbLeg(l1, l2, Math.atan2(y1, x1), Math.atan2(y2, x2), p0, ft);
	}

	/** Thigh plus shank. */
	public double length() {
		return l1 + l2;
	}

	/**
	 * The foot cell of a last segment's cells {k, a, b}: the largest k; of those the one nearest the last hinge's line
	 * (its pivot's a / b); ties: the lowest b, then the lowest a.
	 */
	public static int[] footCell(int[][] lastCells, int[] lastHinge) {
		int[] best = null;
		double half = (lastHinge[3] - 1) / 2.0, pa = lastHinge[1] + half, pb = lastHinge[2] + half;
		for (int[] c : lastCells) {
			if (best == null || c[0] > best[0] || c[0] == best[0] && better(c, best, pa, pb)) {
				best = c;
			}
		}
		return best == null ? null : best.clone();
	}

	private static boolean better(int[] c, int[] b, double pa, double pb) {
		double dc = Math.abs(c[1] - pa) + Math.abs(c[2] - pb), db = Math.abs(b[1] - pa) + Math.abs(b[2] - pb);
		if (dc != db) {
			return dc < db;
		}
		return c[2] != b[2] ? c[2] < b[2] : c[1] < b[1];
	}

	/** {hip pitch, knee pitch} (degrees, clamped to the joint limits) putting the foot at (x, y) from the hip pivot. */
	public double[] joints(double x, double y) {
		double[] a = LimbGait.ik(x, y, l1, l2);
		double hipAbs = Math.toRadians(a[0]), knee = Math.toRadians(a[1]);
		double lim = LimbKinematics.PITCH_MAX;
		return new double[] {LimbKinematics.clamp(Math.toDegrees(hipAbs - rest1), lim),
				LimbKinematics.clamp(Math.toDegrees(knee + rest1 - rest2), lim)};
	}

	private static double along(double[] f, double[] a, double[] b) {
		return f[0] * (b[0] - a[0]) + f[2] * (b[2] - a[2]);
	}
}
