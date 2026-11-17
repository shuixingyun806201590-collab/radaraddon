package com.yourname.radaraddon.limb;

/**
 * LIMB-3: a limb used as a leg. Its first two hinges are hip and knee; the foot is the tip cell of the last segment (the
 * farthest cell along the limb, nearest the line through the last hinge's pivot), a ball of radius {@link #RADIUS} at
 * that cell's centre. The leg swings in the vertical plane of its facing (x along the facing, y up; the hinges' sideways
 * offsets do not change under pitch): thigh = hip pivot → knee pivot (length {@link #l1}, rest angle {@link #rest1}),
 * shank = knee pivot → foot (length {@link #l2}, rest angle {@link #rest2}); built hinges of different sizes put the pivots
 * at different heights, so the rest angles are not always 0. Joints past the knee stay straight (0).
 * <p>
 * R2 (user 11-17 「爬坡 越过障碍 下坡 森林复杂地形」): a limb of three or more hinges is a three-link leg - hip, knee,
 * ankle; shank = knee → ankle ({@link #l2}, {@link #rest2}), foot link = ankle → foot ({@link #l3}, {@link #rest3}); knee
 * and ankle bend alike (the same angle each from the rest pose's line), so the leg folds to about a third of its length
 * with every joint inside ±90° (a two-link leg's ±90° knee stops it at 0.71: offline it could lift a foot 0.7 of a block,
 * not over a log). Joints past the ankle stay straight.
 * <p>
 * Pure (no game classes). Top-level class.
 */
public final class LimbLeg {
	public static final double RADIUS = 0.5;
	/** Segment lengths (blocks) and rest angles (radians, + up) in the leg's plane. */
	public final double l1, l2, rest1, rest2;
	/** R2: the foot link (ankle → foot) of a three-link leg, its rest angle; 0 / 0 = a two-link leg. */
	public final double l3, rest3;
	/** Rest foot centre, relative to the base block's corner. */
	public final double[] foot;
	/** Rest hip pivot, relative to the base block's corner. */
	public final double[] hip;

	public LimbLeg(double l1, double l2, double rest1, double rest2, double[] hip, double[] foot) {
		this(l1, l2, 0.0, rest1, rest2, 0.0, hip, foot);
	}

	/** R2: a three-link leg (l3 > 0) or a two-link one (l3 = 0). */
	public LimbLeg(double l1, double l2, double l3, double rest1, double rest2, double rest3, double[] hip, double[] foot) {
		this.l1 = l1;
		this.l2 = l2;
		this.l3 = l3 > 0.0 ? l3 : 0.0;
		this.rest1 = rest1;
		this.rest2 = rest2;
		this.rest3 = l3 > 0.0 ? rest3 : 0.0;
		this.hip = hip.clone();
		this.foot = foot.clone();
	}

	/** R2: hip, knee and ankle (three links). */
	public boolean threeLink() {
		return l3 > 0.0;
	}

	/** Joints the leg drives (hip and knee; and ankle for three links). */
	public int joints() {
		return threeLink() ? 3 : 2;
	}

	/** The leg of a limb facing {@code facing2d} with these hinges and foot cell {k, a, b}; null = not a leg (under 2 hinges). */
	public static LimbLeg of(int facing2d, int[][] hinges, int[] footCell) {
		if (hinges == null || hinges.length < 2 || footCell == null || footCell.length < 3) {
			return null;
		}
		double[] f = LimbKinematics.forward(facing2d), s = LimbKinematics.right(facing2d);
		double[] p0 = LimbKinematics.pivot(facing2d, hinges[0]), p1 = LimbKinematics.pivot(facing2d, hinges[1]);
		double[] ft = {0.5 + f[0] * footCell[0] + s[0] * footCell[1], 0.5 + footCell[2], 0.5 + f[2] * footCell[0] + s[2] * footCell[1]};
		double x1 = along(f, p0, p1), y1 = p1[1] - p0[1];
		double l1 = Math.hypot(x1, y1);
		if (hinges.length >= 3) {
			double[] p2 = LimbKinematics.pivot(facing2d, hinges[2]);
			double x2 = along(f, p1, p2), y2 = p2[1] - p1[1], x3 = along(f, p2, ft), y3 = ft[1] - p2[1];
			double l2 = Math.hypot(x2, y2), l3 = Math.hypot(x3, y3);
			if (l1 > 0.25 && l2 > 0.25 && l3 > 0.25) {
				return new LimbLeg(l1, l2, l3, Math.atan2(y1, x1), Math.atan2(y2, x2), Math.atan2(y3, x3), p0, ft);
			}
		}
		double x2 = along(f, p1, ft), y2 = ft[1] - p1[1];
		double l2 = Math.hypot(x2, y2);
		if (!(l1 > 0.25 && l2 > 0.25)) {
			return null;
		}
		return new LimbLeg(l1, l2, Math.atan2(y1, x1), Math.atan2(y2, x2), p0, ft);
	}

	/** Thigh plus shank (plus the foot link). */
	public double length() {
		return l1 + l2 + l3;
	}

	/**
	 * R2: the shortest hip-to-foot distance the knee allows - bent as far as its joint limit ({@link LimbKinematics#PITCH_MAX}
	 * from the rest pose) lets it (a straight leg of two equal halves: 0.71 of its length; the hinge's D shape keeps ±90°
	 * inside its own cube, LIMB-2).
	 */
	public double minReach() {
		if (threeLink()) {
			return reach3(bendMin3());
		}
		double fold = Math.min(Math.PI, Math.toRadians(LimbKinematics.PITCH_MAX) + (rest1 - rest2));
		return Math.sqrt(Math.max(0.0, l1 * l1 + l2 * l2 + 2.0 * l1 * l2 * Math.cos(fold)));
	}

	/** Three links: the most knee and ankle can bend (joint value, radians, ≤ 0: forward) - their limit. */
	private double bendMin3() {
		return -Math.min(0.9 * Math.PI, Math.toRadians(LimbKinematics.PITCH_MAX));
	}

	/**
	 * Three links, knee and ankle at joint value k each: the chain's end from the hip, in the frame of the thigh's rest
	 * direction turned by the hip joint {x, y} (at k = 0 the rest pose's chain).
	 */
	private double[] end3(double k) {
		double b2 = rest2 - rest1 + k, b3 = rest3 - rest1 + 2.0 * k;
		return new double[] {l1 + l2 * Math.cos(b2) + l3 * Math.cos(b3), l2 * Math.sin(b2) + l3 * Math.sin(b3)};
	}

	/** Three links: where joints {hip, knee, ankle} (degrees) put the foot from the hip pivot {x, y} (tests and logs). */
	public double[] fk3(double hipDeg, double kneeDeg, double ankleDeg) {
		double a1 = rest1 + Math.toRadians(hipDeg), a2 = rest2 + Math.toRadians(hipDeg + kneeDeg),
				a3 = rest3 + Math.toRadians(hipDeg + kneeDeg + ankleDeg);
		return new double[] {l1 * Math.cos(a1) + l2 * Math.cos(a2) + l3 * Math.cos(a3), l1 * Math.sin(a1) + l2 * Math.sin(a2) + l3 * Math.sin(a3)};
	}

	private double reach3(double k) {
		double[] e = end3(k);
		return Math.hypot(e[0], e[1]);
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
		if (threeLink()) {
			return joints3(x, y);
		}
		double[] a = LimbGait.ik(x, y, l1, l2);
		double hipAbs = Math.toRadians(a[0]), knee = Math.toRadians(a[1]);
		double lim = LimbKinematics.PITCH_MAX;
		return new double[] {LimbKinematics.clamp(Math.toDegrees(hipAbs - rest1), lim),
				LimbKinematics.clamp(Math.toDegrees(knee + rest1 - rest2), lim)};
	}

	/**
	 * Three links: {hip, knee, ankle} pitches putting the foot at (x, y) from the hip pivot - knee and ankle bent alike
	 * (k from the rest line each; the reach shrinks as k grows, found by bisection), the hip turning the whole chain onto
	 * the target's direction. Out of reach: the nearest reach on that direction. Clamped to the joint limits.
	 */
	private double[] joints3(double x, double y) {
		double d = Math.hypot(x, y), lo = bendMin3(), hi = 0.0;
		if (!(d < reach3(0.0))) {
			lo = 0.0;
		} else if (!(d > reach3(lo))) {
			hi = lo;
		} else {
			for (int i = 0; i < 48; i++) {
				double mid = 0.5 * (lo + hi);
				if (reach3(mid) > d) {
					hi = mid;
				} else {
					lo = mid;
				}
			}
		}
		double k = 0.5 * (lo + hi);
		double[] e = end3(k);
		double theta = Math.atan2(y, x) - Math.atan2(e[1], e[0]) - rest1;
		double lim = LimbKinematics.PITCH_MAX;
		return new double[] {LimbKinematics.clamp(Math.toDegrees(theta), lim), LimbKinematics.clamp(Math.toDegrees(k), lim),
				LimbKinematics.clamp(Math.toDegrees(k), lim)};
	}

	private static double along(double[] f, double[] a, double[] b) {
		return f[0] * (b[0] - a[0]) + f[2] * (b[2] - a[2]);
	}
}
