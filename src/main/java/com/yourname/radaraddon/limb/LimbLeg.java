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
 * R3e (user 11-17, the reference picture's arched leg): a three-link leg whose ankle is a wide-angle joint
 * ({@link LimbKinematics#PITCH_WIDE}) stands and walks arched ({@link #arch()}): thigh down and out, shank level (R3h: a
 * little below, {@link #ARCH_SHANK}), the foot link coming back in and down under the body ({@link #ARCH_TILT}); walking, hip-to-ankle and the foot link work as
 * a two-link leg whose knee - the ankle - stands up and out, the real knee bending only to reach further or fold higher
 * ({@link #archFamily}).
 * <p>
 * Pure (no game classes). Top-level class.
 */
public final class LimbLeg {
    private float mountYaw;
    double mountYaw() { return mountYaw; }

    private LimbLeg mounted(int[][] hinges) {
        mountYaw = LimbKinematics.mountYaw(hinges);
        return this;
    }
	public static final double RADIUS = 0.5;
	/** Segment lengths (blocks) and rest angles (radians, + up) in the leg's plane. */
	public final double l1, l2, rest1, rest2;
	/** R2: the foot link (ankle → foot) of a three-link leg, its rest angle; 0 / 0 = a two-link leg. */
	public final double l3, rest3;
	/** Rest foot centre, relative to the base block's corner. */
	public final double[] foot;
	/** Rest hip pivot, relative to the base block's corner. */
	public final double[] hip;
	/** R3e: each joint's pitch limit either way at most (degrees): hip, knee, ankle (LimbKinematics#pitchLimit of its hinge). */
	public final double limHip, limKnee, limAnkle;
	/**
	 * R3h: each joint's pitch range (degrees, lowest / highest; LimbKinematics#pitchMin / #pitchMax of its hinge): a wide-angle
	 * joint bends one way only (user 11-18: the player places it the way it is to bend).
	 */
	public final double loHip, hiHip, loKnee, hiKnee, loAnkle, hiAnkle;
	/**
	 * R3e: an arched leg standing - its foot link off straight down (radians; negative: the ankle out past the foot, the
	 * foot link coming back in under the body, the feet nearly under the hips as in the reference picture) and its thigh's
	 * angle (the shank level). Offline (2/3/5 leg, a 5 x 8 body): at -30° the feet stood 1.9 out, the walker 5.7 high on a
	 * 5-wide stance, and it rolled 10-14° in a 15°/s turn; at -42° (feet 1.1 out, 5.1 high) 5°, every terrain through.
	 */
	public static final double ARCH_TILT = Math.toRadians(-42.0), ARCH_THIGH = Math.toRadians(-45.0);
	/**
	 * R3h (user 11-18: the wide-angle joint bends 0..130 one way): an arched leg's shank stands this far below level (radians):
	 * level, the stand put the ankle at 132° (past 130; the posture search sat on the limit, -130, with no fold left - offline
	 * rough ground turning tilted 36°, the forest rolled it over); 10° down takes 10° off the ankle, the feet as far out. 8°
	 * short of its limit a foot 0.6 up puts the ankle there and knee and hip fold instead (three times the joint travel): over
	 * uneven ground it tips more than R3e's (user 11-18 accepted; one way to 150° behaves as R3e bit for bit; card 17).
	 */
	public static final double ARCH_SHANK = Math.toRadians(10.0);
	/**
	 * R3e: an arched leg's heights (blocks below the hip) are kept this far inside the band its posture reaches across a
	 * stride ({@link #foldLimit()} / {@link #reachLimit()}): past it the foot falls short of where it is asked.
	 */
	public static final double ARCH_BAND_MARGIN = 0.1;
	/** R3e: the most a joint may move (degrees) between two arched postures a band step (0.02 block) apart. */
	public static final double ARCH_STEP_MAX = 5.0;
	/**
	 * R3e: an arched leg's ankle - the knee of its hip-to-ankle / foot-link two-link leg - opens at most this far (radians;
	 * π = straight): reaching further, its knee straightens instead (hip-to-ankle longer) - a two-link leg turns ever
	 * faster as it straightens (offline the ankle turned 40° in a twentieth of a block at full stretch).
	 */
	public static final double ARCH_OPEN_MAX = Math.toRadians(150.0);
	/** R3e: the leg stands and walks arched ({@link #arch()}); its band of heights (NaN: not arched). */
	private final boolean arched;
	private final double archLow, archHigh;

	public LimbLeg(double l1, double l2, double rest1, double rest2, double[] hip, double[] foot) {
		this(l1, l2, 0.0, rest1, rest2, 0.0, hip, foot);
	}

	/** R2: a three-link leg (l3 > 0) or a two-link one (l3 = 0). */
	public LimbLeg(double l1, double l2, double l3, double rest1, double rest2, double rest3, double[] hip, double[] foot) {
		this(l1, l2, l3, rest1, rest2, rest3, hip, foot, LimbKinematics.PITCH_MAX, LimbKinematics.PITCH_MAX, LimbKinematics.PITCH_MAX);
	}

	/** R3e: with each joint's pitch limit (degrees, either way). */
	public LimbLeg(double l1, double l2, double l3, double rest1, double rest2, double rest3, double[] hip, double[] foot, double limHip,
			double limKnee, double limAnkle) {
		this(l1, l2, l3, rest1, rest2, rest3, hip, foot, new double[] {-limHip, -limKnee, -limAnkle}, new double[] {limHip, limKnee, limAnkle});
	}

	/** R3h: with each joint's pitch range (degrees): {@code lo} / {@code hi} = {hip, knee, ankle}. */
	public LimbLeg(double l1, double l2, double l3, double rest1, double rest2, double rest3, double[] hip, double[] foot, double[] lo, double[] hi) {
		this.loHip = lo[0];
		this.hiHip = hi[0];
		this.loKnee = lo[1];
		this.hiKnee = hi[1];
		this.loAnkle = l3 > 0.0 ? lo[2] : -LimbKinematics.PITCH_MAX;
		this.hiAnkle = l3 > 0.0 ? hi[2] : LimbKinematics.PITCH_MAX;
		this.limHip = Math.max(-loHip, hiHip);
		this.limKnee = Math.max(-loKnee, hiKnee);
		this.limAnkle = Math.max(-loAnkle, hiAnkle);
		this.l1 = l1;
		this.l2 = l2;
		this.l3 = l3 > 0.0 ? l3 : 0.0;
		this.rest1 = rest1;
		this.rest2 = rest2;
		this.rest3 = l3 > 0.0 ? rest3 : 0.0;
		this.hip = hip.clone();
		this.foot = foot.clone();
		double[] band = threeLink() && this.loAnkle < -LimbKinematics.PITCH_MAX ? archBand() : null;   // R3h: an ankle folding down past 90°
		this.arched = band != null;
		this.archLow = band != null ? band[0] : Double.NaN;
		this.archHigh = band != null ? band[1] : Double.NaN;
	}

	/**
	 * R3e: {lowest, highest} height (blocks below the hip) the arched posture reaches ({@link #archFamily}) across a stride
	 * either side of where it stands ({@link LimbGait#STRIDE_MAX} of its size, a quarter block more), {@link #ARCH_BAND_MARGIN}
	 * inside; null when it does not reach the stand itself, or the band is under a block (the leg then walks as any
	 * three-link leg). Offline, a 2/3/5 leg: 0.9-9.2 (the knee folding the other way above the hip-to-ankle line lets the
	 * foot come up high - bent the usual way the ±150° ankle closed at 3.5 below the hip, the front legs folded flat up a
	 * slope with no lift left and the walker rolled over). R3h (one way, 0..130): 1.95-9.25.
	 */
	private double[] archBand() {
		double h0 = archStand(), out0 = archOut(h0), half = 0.5 * LimbGait.STRIDE_MAX * h0 / LimbGait.HEIGHT + 0.25;
		double low = 0.0, high = Double.POSITIVE_INFINITY, step = 0.02;
		for (int k = -2; k <= 2; k++) {
			double x = out0 + half * k / 2.0;
			double[] q0 = archFamily(x, -h0);
			if (q0 == null) {
				return null;
			}
			double y = -h0;
			for (double[] q = q0, n; y + step < 0.0 && (n = archFamily(x, y + step)) != null && archSmooth(q, n); q = n) {
				y += step;
			}
			low = Math.max(low, -y);
			y = -h0;
			for (double[] q = q0, n; y - step > -length() && (n = archFamily(x, y - step)) != null && archSmooth(q, n); q = n) {
				y -= step;
			}
			high = Math.min(high, -y);
		}
		low += ARCH_BAND_MARGIN;
		high -= ARCH_BAND_MARGIN;
		return high - low >= 1.0 ? new double[] {low, high} : null;
	}

	/** R3e: an arched leg's stand height (the thigh at ARCH_THIGH, the shank ARCH_SHANK below level (R3h), the foot link at ARCH_TILT). */
	private double archStand() {
		return -l1 * Math.sin(ARCH_THIGH) + l2 * Math.sin(ARCH_SHANK) + l3 * Math.cos(ARCH_TILT);
	}

	/** R3e: how far out an arched leg's foot stands at height h - the shank as it stands, the thigh coming down what shank and foot link do not. */
	private double archOut(double h) {
		double sin = Math.max(-1.0, Math.min(0.0, (l3 * Math.cos(ARCH_TILT) + l2 * Math.sin(ARCH_SHANK) - h) / l1));
		return l1 * Math.sqrt(1.0 - sin * sin) + l2 * Math.cos(ARCH_SHANK) + l3 * Math.sin(ARCH_TILT);
	}

	/**
	 * R3e: two arched postures a band step apart are one posture moving (no joint more than {@link #ARCH_STEP_MAX}): at
	 * the very top of the fold two postures with the ankle at its limit meet (R3e's ±150: offline 1.3 under a 2/3/5 leg's
	 * hip, the knee -34 / +88, the ankle -150 / +150; R3h's -130: 1.85) - the band stops below that.
	 */
	private static boolean archSmooth(double[] a, double[] b) {
		for (int k = 0; k < 3; k++) {
			if (Math.abs(a[k] - b[k]) > ARCH_STEP_MAX) {
				return false;
			}
		}
		return true;
	}

	/**
	 * R3e: {hip, knee, ankle} (degrees) of the arched posture with the knee bent {@code beta} (radians off the thigh's
	 * line) putting the foot at (x, y): hip-to-ankle one link, the foot link the other of a two-link leg whose knee - the
	 * ankle - stands up and out, above the hip-to-foot line, opening at most {@link #ARCH_OPEN_MAX}; null where that does
	 * not reach or a joint would pass its limit.
	 */
	private double[] archBent(double x, double y, double beta) {
		double d = Math.sqrt(l1 * l1 + l2 * l2 + 2.0 * l1 * l2 * Math.cos(beta)), dist = Math.hypot(x, y);
		if (!(dist > 1.0e-9) || (d * d + l3 * l3 - dist * dist) / (2.0 * d * l3) < Math.cos(ARCH_OPEN_MAX)) {
			return null;
		}
		double c = (d * d + dist * dist - l3 * l3) / (2.0 * d * dist);
		if (!(c >= -1.0 && c <= 1.0)) {
			return null;
		}
		double a = Math.atan2(y, x) + Math.acos(c), ax = d * Math.cos(a), ay = d * Math.sin(a);
		return upright3(x, y, Math.atan2(y - ay, x - ax) + 0.5 * Math.PI, beta < 0.0 ? -1.0 : 1.0, 0.0);
	}

	/**
	 * R3e: the arched posture at the knee bend nearest the stand's ({@link #ARCH_THIGH} off level, the shank level; R3h:
	 * {@link #ARCH_SHANK} below) that reaches (x, y) within every limit: further out the knee straightens (the ankle would
	 * open past ARCH_OPEN_MAX), high under the hip it straightens on through and bends the other way, the knee above the
	 * hip-to-ankle line (the ankle's limit would close first; R3h: folding up, the ankle rides its -130 while the knee
	 * bends on) - continuous: the bend is the search's own variable; 2° steps out, then halved down to a
	 * hundred-thousandth of a degree (a joint target each tick, every leg: kept cheap). Null: none does.
	 */
	private double[] archFamily(double x, double y) {
		double b0 = -ARCH_THIGH - ARCH_SHANK, lo = -Math.toRadians(170.0), hi = Math.toRadians(170.0), step = Math.toRadians(2.0);
		double[] q = archBent(x, y, b0);
		if (q != null) {
			return q;
		}
		for (int i = 1; i <= 90; i++) {
			for (int sgn = 1; sgn >= -1; sgn -= 2) {
				double b = b0 + sgn * i * step;
				if (b < lo || b > hi || archBent(x, y, b) == null) {
					continue;
				}
				double good = b, bad = b0 + sgn * (i - 1) * step;
				for (int j = 0; j < 22; j++) {
					double mid = 0.5 * (bad + good);
					if (archBent(x, y, mid) != null) {
						good = mid;
					} else {
						bad = mid;
					}
				}
				return archBent(x, y, good);
			}
		}
		return null;
	}

	/** R3e: the highest a foot may be held below its hip (blocks): an arched leg's band; 0 for any other. */
	public double foldLimit() {
		return arched ? archLow : 0.0;
	}

	/** R3e: the deepest a foot may be held below its hip (blocks): an arched leg's band; infinite for any other. */
	public double reachLimit() {
		return arched ? archHigh : Double.POSITIVE_INFINITY;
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
		double end=footCell[0]+LimbKinematics.offset(hinges[hinges.length-1]);
		double[] ft = {0.5 + f[0] * end + s[0] * footCell[1], 0.5 + footCell[2], 0.5 + f[2] * end + s[2] * footCell[1]};
		// Lengths and the carried foot cell stay in the build frame. The hip is a body-space point.
        double[] hip = LimbKinematics.mountedPoint(p0, LimbKinematics.mountYaw(hinges));
        double x1 = along(f, p0, p1), y1 = p1[1] - p0[1];
		double l1 = Math.hypot(x1, y1);
		if (hinges.length >= 3) {
			double[] p2 = LimbKinematics.pivot(facing2d, hinges[2]);
			double x2 = along(f, p1, p2), y2 = p2[1] - p1[1], x3 = along(f, p2, ft), y3 = ft[1] - p2[1];
			double l2 = Math.hypot(x2, y2), l3 = Math.hypot(x3, y3);
			if (l1 > 0.25 && l2 > 0.25 && l3 > 0.25) {
				return new LimbLeg(l1, l2, l3, Math.atan2(y1, x1), Math.atan2(y2, x2), Math.atan2(y3, x3), hip, ft,
						new double[] {LimbKinematics.pitchMin(hinges[0]), LimbKinematics.pitchMin(hinges[1]), LimbKinematics.pitchMin(hinges[2])},
						new double[] {LimbKinematics.pitchMax(hinges[0]), LimbKinematics.pitchMax(hinges[1]), LimbKinematics.pitchMax(hinges[2])}).mounted(hinges);
			}
		}
		double x2 = along(f, p1, ft), y2 = ft[1] - p1[1];
		double l2 = Math.hypot(x2, y2);
		if (!(l1 > 0.25 && l2 > 0.25)) {
			return null;
		}
		return new LimbLeg(l1, l2, 0.0, Math.atan2(y1, x1), Math.atan2(y2, x2), 0.0, hip, ft,
				new double[] {LimbKinematics.pitchMin(hinges[0]), LimbKinematics.pitchMin(hinges[1]), -LimbKinematics.PITCH_MAX},
				new double[] {LimbKinematics.pitchMax(hinges[0]), LimbKinematics.pitchMax(hinges[1]), LimbKinematics.PITCH_MAX}).mounted(hinges);
	}

	/**
	 * R3h: {@code a} (radians) within [lo, hi] (degrees) - exactly, as R3e's |a| ≤ its limit (offline a billionth of a radian
	 * of slack moved the posture search's last halving and the arched forest course went 10.8° → 25.8°: that case turns on a
	 * hair).
	 */
	private static boolean within(double a, double lo, double hi) {
		return a >= Math.toRadians(lo) && a <= Math.toRadians(hi);
	}

	/**
	 * R3h: a wide-angle joint placed the wrong way up for this leg (user 11-18: the player chooses which way it bends): the
	 * stand the leg would take with its joints free either way puts a joint outside its range (an arched ankle needs to fold
	 * down; bending up it cannot). The walk refuses such a leg and says so (LimbWalk).
	 */
	public boolean wrongWay() {
		LimbLeg free = new LimbLeg(l1, l2, l3, rest1, rest2, rest3, hip, foot, limHip, limKnee, limAnkle);
		double h = free.standHeight();
		double[] q = free.joints(free.standOut(h), -h, 1.0);
		double[] lo = {loHip, loKnee, loAnkle}, hi = {hiHip, hiKnee, hiAnkle};
		for (int k = 0; k < q.length && k < 3; k++) {
			if (q[k] < lo[k] - 0.5 || q[k] > hi[k] + 0.5) {
				return true;
			}
		}
		return false;
	}

	/** R3e: a three-link leg whose ankle is a wide-angle joint: it stands and walks arched. */
	public boolean arch() {
		return arched;
	}

	/**
	 * R3e: how far below its hip the leg stands (blocks): {@link LimbGait#HEIGHT} of its length; arched: the thigh at
	 * {@link #ARCH_THIGH}, the shank {@link #ARCH_SHANK} below level (R3h; R3e level), the foot link at {@link #ARCH_TILT}
	 * (a 2/3/5 leg: R3e 5.13 of 10, R3h 5.65).
	 */
	public double standHeight() {
		return arch() ? archStand() : LimbGait.HEIGHT * length();
	}

	/**
	 * R3e: the leg's size as a walker (blocks; what stride, lift and the speeds scale with): its length; an arched leg as
	 * long as a leg standing as high ({@link #standHeight()} over {@link LimbGait#HEIGHT}: a 2/3/5 leg 6.2, not 10 - its
	 * hip and knee do the stride, the long foot link only holds it up; offline a 2-block stride needed the hip 63° and the
	 * knee 62° a step).
	 */
	public double size() {
		return arch() ? standHeight() / LimbGait.HEIGHT : length();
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
		double fold = Math.min(Math.PI, Math.toRadians(limKnee) + (rest1 - rest2));
		return Math.sqrt(Math.max(0.0, l1 * l1 + l2 * l2 + 2.0 * l1 * l2 * Math.cos(fold)));
	}

	/** Three links: the most knee and ankle can bend (joint value, radians, ≤ 0: forward) - their limit. */
	private double bendMin3() {
		return -Math.min(0.9 * Math.PI, Math.toRadians(Math.min(limKnee, Math.min(limAnkle, LimbKinematics.PITCH_MAX))));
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

	/**
	 * R3 (user 11-17 「前肢总是好像跪在台阶或者地上」): the knee bend that sets how far a three-link leg's foot stands out
	 * from under its hip ({@link #standOut}: its foot link upright, the knee bent this much). Offline (2/2/2, stand 5): the foot
	 * 1.2 out, posture 0.6 (LimbWalkPlan#UPRIGHT) stands the foot link 13° off upright (R2: 34-48°, folded on a step 55°) with
	 * the joints at most 130-160 deg/s walking, 360 over an obstacle; under the hip it cannot stand upright without the knee
	 * at its limit (lifting then turned the ankle at 860 deg/s); 1.7 out the legs ran out of reach on a stride's ends.
	 */
	public static final double KNEE_STAND = 80.0;

	/** R3: the foot-link posture holds up to UPRIGHT_NEAR of the leg's length from hip to foot, is gone by UPRIGHT_FAR. */
	public static final double UPRIGHT_NEAR = 0.94, UPRIGHT_FAR = 0.97;

	/**
	 * R3: how far (blocks, along the leg's facing) a three-link leg's foot stands out from under the hip at height
	 * {@code h} so that its foot link can stand upright with the knee bent {@link #KNEE_STAND}: the thigh reaches out, the
	 * shank and foot link come down under the knee. Oblique legs need a lever arm for the hip yaw to track a straight stride.
	 */
	public double standOut(double h) {
		if (!(h > 0.0)) {
			return 0.0;
		}
		if (arch()) {
			return archOut(h);   // R3e
		}
		double offset = 0.0;
		if (mountYaw % 90.0 != 0.0) {
			double reach = 0.93 * length();
			offset = Math.min(0.26 * length(), Math.sqrt(Math.max(0.0, reach * reach - h * h)));
		}
		if (!threeLink()) return offset;
		double k = Math.toRadians(KNEE_STAND);
		double d2 = l1 * l1 + l2 * l2 + 2.0 * l1 * l2 * Math.cos(k), down = h - l3;
		return down > 0.0 && d2 > down * down ? Math.max(offset, Math.sqrt(d2 - down * down)) : offset;
	}

	/** {hip pitch, knee pitch} (degrees, clamped to the joint limits) putting the foot at (x, y) from the hip pivot. */
	public double[] joints(double x, double y) {
		return joints(x, y, 0.0);
	}

	/**
	 * As {@link #joints(double, double)}; R3: a three-link leg holds its foot link {@code upright} (0..1) of the way from
	 * where knee and ankle bent alike put it (0, the R2 leg: folds furthest for the least joint travel - a fast walk) to
	 * straight down (1: standing, walking - the foot link as near upright as the joint limits let it).
	 */
	public double[] joints(double x, double y, double upright) {
		if (arch()) {
			return archJoints(x, y);
		}
		if (threeLink()) {
			double[] eq = joints3(x, y);
			// near straight the posture gives way: an upright foot link off the shank's line straightens hip-to-ankle first
			// (a 2/2/2 leg with its foot link 36° off reaches 5.74, not 6 - offline the knee jumped 0 to 5° in 0.01 of a block)
			double far = (UPRIGHT_FAR - Math.hypot(x, y) / length()) / (UPRIGHT_FAR - UPRIGHT_NEAR);
			double u = Math.min(1.0, upright) * Math.max(0.0, Math.min(1.0, far));
			return u > 0.0 ? joints3Upright(x, y, u, eq) : eq;
		}
		double[] a = LimbGait.ik(x, y, l1, l2);
		double hipAbs = Math.toRadians(a[0]), knee = Math.toRadians(a[1]);
		return new double[] {LimbKinematics.clamp(Math.toDegrees(hipAbs - rest1), loHip, hiHip),
				LimbKinematics.clamp(Math.toDegrees(knee + rest1 - rest2), loKnee, hiKnee)};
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
		return new double[] {LimbKinematics.clamp(Math.toDegrees(theta), loHip, hiHip), LimbKinematics.clamp(Math.toDegrees(k), loKnee, hiKnee),
				LimbKinematics.clamp(Math.toDegrees(k), loAnkle, hiAnkle)};
	}

	/**
	 * R3, three links: {hip, knee, ankle} putting the foot at (x, y) with the foot link {@code upright} of the way from its
	 * angle in {@code eq} (knee and ankle bent alike) to straight down - or, where the joint limits do not allow that, the
	 * nearest angle toward eq's that they do (found on 0.5° steps, then halved down; eq's own always does). The knee bends
	 * the way eq's does. Continuous in (x, y, upright) as long as the allowed angles stay one stretch.
	 */
	private double[] joints3Upright(double x, double y, double upright, double[] eq) {
		double d = Math.hypot(x, y);
		if (!(d < reach3(0.0)) || !(d > reach3(bendMin3()))) {
			return eq;
		}
		double tiltEq = wrap(rest3 + Math.toRadians(eq[0] + eq[1] + eq[2]) + 0.5 * Math.PI);
		double bend = rest2 - rest1 + Math.toRadians(eq[1]) > 0.0 ? 1.0 : -1.0;
		double want = (1.0 - upright) * tiltEq;
		double[] q = upright3(x, y, want, bend);
		if (q != null) {
			return q;
		}
		double step = Math.toRadians(0.5) * Math.signum(tiltEq - want), bad = want;
		int n = (int) Math.ceil(Math.abs(tiltEq - want) / Math.abs(step));
		for (int i = 1; i <= n; i++) {
			double t = i == n ? tiltEq : want + i * step;
			if (upright3(x, y, t, bend) != null) {
				double good = t;
				for (int j = 0; j < 30; j++) {
					double mid = 0.5 * (bad + good);
					if (upright3(x, y, mid, bend) != null) {
						good = mid;
					} else {
						bad = mid;
					}
				}
				return upright3(x, y, good, bend);
			}
			bad = t;
		}
		return eq;
	}

	/**
	 * R3: {hip, knee, ankle} (degrees) with the foot link {@code tilt} (radians) from straight down and the foot at (x, y):
	 * the ankle above the foot along that link, hip and knee reaching it as a two-link leg bent {@code bend} (±1); null
	 * where that cannot reach or a joint would pass its limit.
	 */
	private double[] upright3(double x, double y, double tilt, double bend) {
		return upright3(x, y, tilt, bend, 0.0);
	}

	/** As above, the knee bent at least {@code minBend} (radians, its angle off the thigh's line); null where it would not be. */
	private double[] upright3(double x, double y, double tilt, double bend, double minBend) {
		double phi = tilt - 0.5 * Math.PI, ax = x - l3 * Math.cos(phi), ay = y - l3 * Math.sin(phi);
		double c = (ax * ax + ay * ay - l1 * l1 - l2 * l2) / (2.0 * l1 * l2);
		if (!(c >= -1.0 && c <= 1.0)) {
			return null;
		}
		double beta = bend * Math.acos(c);
		if (Math.abs(beta) < minBend) {
			return null;
		}
		double a1 = Math.atan2(ay, ax) - Math.atan2(l2 * Math.sin(beta), l1 + l2 * Math.cos(beta));
		double hip = wrap(a1 - rest1), knee = wrap(beta - (rest2 - rest1)), ankle = wrap(phi - rest3 - hip - knee);
		if (!within(hip, loHip, hiHip) || !within(knee, loKnee, hiKnee) || !within(ankle, loAnkle, hiAnkle)) {
			return null;
		}
		return new double[] {Math.toDegrees(hip), Math.toDegrees(knee), Math.toDegrees(ankle)};
	}

	/**
	 * R3e: {hip, knee, ankle} of an arched leg putting the foot at (x, y) ({@link #archFamily}: hip-to-ankle and the long
	 * foot link a two-link leg, its knee - the ankle - up and out; the real knee as bent as it stands while it can).
	 * Offline: the foot link held at {@link #ARCH_TILT} moved the ankle as far as the foot, the 2-block hip-knee turning 63°
	 * and 62° a 2-block stride (a 1 m/s trot planned at 0.8, a 3 m/s one tipped 23°); this way the joints move like a
	 * plain two-link leg's (the plan's worst 3.3°/tick at a 3 s cycle, not 9-22). Past what the posture reaches (the
	 * ankle's limit closing over a foot high under the hip, the knee straight at full stretch): the foot as far toward
	 * (x, y) as it does, from where it stands (continuous; offline, falling back to knee and ankle bent alike jumped the
	 * joints 116° and put the foot a block off). Not even standing: knee and ankle bent alike.
	 */
	private double[] archJoints(double x, double y) {
		double[] q = archFamily(x, y);
		if (q != null) {
			return q;
		}
		double h0 = archStand(), sx = archOut(h0), sy = -h0;
		if (archFamily(sx, sy) == null) {
			return joints3(x, y);
		}
		double good = 0.0, bad = 1.0;
		for (int j = 0; j < 20; j++) {
			double mid = 0.5 * (good + bad);
			if (archFamily(sx + mid * (x - sx), sy + mid * (y - sy)) != null) {
				good = mid;
			} else {
				bad = mid;
			}
		}
		return archFamily(sx + good * (x - sx), sy + good * (y - sy));
	}

	/** An angle (radians) in (−π, π]. */
	private static double wrap(double a) {
		double r = a % (2.0 * Math.PI);
		return r > Math.PI ? r - 2.0 * Math.PI : r <= -Math.PI ? r + 2.0 * Math.PI : r;
	}

	private static double along(double[] f, double[] a, double[] b) {
		return f[0] * (b[0] - a[0]) + f[2] * (b[2] - a[2]);
	}
}
