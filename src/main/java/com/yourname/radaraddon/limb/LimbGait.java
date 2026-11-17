package com.yourname.radaraddon.limb;

/**
 * LIMB-3 test walker gait: a leg is a limb whose first two hinges are hip and knee, pointing down from its base and
 * swinging in the plane of its facing. Front legs face the walking direction, hind legs face back ({@code direction}
 * −1: the foot path is mirrored and their knees bend backward, like a dog's): a body lying on its belly then comes up
 * with its front feet ahead and its hind feet behind (offline walker: with every leg facing forward all feet landed ahead
 * of the centre of mass and it went over backward).
 * <ul>
 *   <li>Foot path (relative to the hip, x along the facing, y up), cycle position c in [0, 1): stance for
 *       {@code duty} of the cycle - the foot runs from +stride/2 to −stride/2 at constant speed (the body goes forward
 *       by as much); swing - back to the front (below), lifted by lift·sin²(π s) (it leaves and lands with no vertical
 *       speed: the offline walker's first try landed at 4–7 m/s and kicked the body).</li>
 *   <li>The stride and lift grow from nothing over the first cycle after the walk starts and shrink back over one cycle
 *       when it stops (the first try switched straight from standing to mid-stride: the planted feet were dragged at
 *       7 m/s and the body was thrown into a spin; stopping straight to standing coasted 1.6 m).</li>
 *   <li>Two-link IK: thigh L1 (hip pivot to knee pivot), shank L2 (knee pivot to the foot); the knee bends forward
 *       (knee pitch ≤ 0) so the hip stays inside its ±90°. Unreachable targets are stretched toward, angles clamped
 *       ({@link LimbLeg#joints}: rest angles of hinges built at different heights taken off).</li>
 *   <li>Sizes follow the legs ({@link LimbWalkPlan}): stand height 5/6, stride 1/5 (R1: up to {@link #STRIDE_MAX} when
 *       fast), lift 1/10 (R1: up to half again when fast) of L1 + L2 (of the shortest leg; every foot on one ground plane).</li>
 *   <li>Patterns: TROT (diagonal pairs, half a cycle apart, duty 0.65: all four down for a moment at each change) and
 *       CRAWL (one leg at a time, the lateral sequence: left hind, left fore, right hind, right fore; duty 0.8 - offline
 *       at 0.75 the centre of mass sat on the support triangle's edge for part of every step: a 0.3 m/s crawl made 0.57
 *       of its speed and rocked 6–9° (R1 swing: 0.61, 5.8°; at 0.8: 0.75, 2.6°); the lateral sequence tilts a little
 *       less than the diagonal one when slow).</li>
 *   <li>Swing (R1, user 11-17 「能否让他跑的更快」): for the first {@link #HOLD} and the last {@link #HOLD_LAND} of the
 *       swing the foot keeps the stance velocity - it stands still in the ground's frame and only rises / sinks; between
 *       them it goes forward on a cubic Hermite curve with those end velocities. LIMB-3's swing rose and landed straight
 *       in the body's frame: a landing foot met the ground at the body's speed and braked it (at a run, every step). A
 *       Hermite over the whole swing (no holds) still had the hind feet touch down early at a run (the body a little low
 *       with only the diagonal pair down) while swinging forward at 4–7 m/s: friction pegged at μN against the walk; the
 *       longer hold at landing makes an early touchdown a touchdown at ground speed.</li>
 *   <li>R1 trot duty by speed ({@link #duty(int, double, double)}) and the stride / cycle by speed ({@link LimbWalkPlan}):
 *       the trot's top speed is set by how fast the joints can follow ({@link #JOINT_TICK_MAX}), 2.5 m/s offline with
 *       3 + 3 block legs (LIMB-3: 1.15 m/s cap, 0.73 m/s achieved at 0.8 asked). Longer legs walk faster.</li>
 *   <li>Joint speeds: standing up / settling 20°/s (a body lying on its belly is pushed up slowly: at 45°/s the feet
 *       sank so deep the springs threw it to twice its height), walking 180°/s. A walk starts {@link #startDelay} after it
 *       was asked: when every leg has had time to stand at 20°/s plus {@link #SETTLE_TICKS} (every leg the same tick, or
 *       the gait is not a gait).</li>
 * </ul>
 * Pure (no game classes). Top-level class.
 */
public final class LimbGait {
	public static final int OFF = 0, STAND = 1, TROT = 2, CRAWL = 3;
	public static final double HEIGHT = 5.0 / 6.0, STRIDE = 0.2, LIFT = 0.1;
	/**
	 * The cycle a walk keeps while it is slow: below the speed it gives at {@link #STRIDE} the stride stays, above it the
	 * stride grows (up to {@link #STRIDE_MAX}) at this cycle, then the cycle shortens down to what the joints can follow
	 * ({@link LimbWalkPlan}).
	 */
	public static final double MIN_CYCLE = 1.6;
	/** R1: the fast trot's duty, and the speeds (legs per second) it blends in between. */
	public static final double DUTY_FAST = 0.5, Q_SLOW = 0.2, Q_FAST = 0.35;
	/** Share of the swing at lift-off / at landing the foot stands still in the ground's frame (only rises / sinks). */
	public static final double HOLD = 0.12, HOLD_LAND = 0.2;
	/**
	 * Longest stride (share of the leg) a fast walk takes (offline at 0.4: the body pitched 7–9° on the diagonal pair and
	 * the feet slipped 9–12 m/s at the top speed; 0.3: 2.8°, 2.2 m/s).
	 */
	public static final double STRIDE_MAX = 0.3;
	/** Extra lift (share of LIFT) a fully fast trot takes: more clearance for the swinging feet. */
	public static final double LIFT_FAST = 0.5;
	/** Most a joint target may move in one tick (degrees): the servo does 180°/s = 9 per tick, kept a tenth below. */
	public static final double JOINT_TICK_MAX = 8.1;
	/** Ticks a walk waits after the legs could stand (the body stops bouncing). */
	public static final int SETTLE_TICKS = 20;
	/** Joint speeds (deg/s): standing / settling, walking. */
	public static final double STAND_SPEED = 20.0, WALK_SPEED = 180.0;

	private LimbGait() {}

	public static double duty(int pattern) {
		return pattern == CRAWL ? 0.8 : 0.65;
	}

	/**
	 * R1: the trot's duty by speed - {@link #duty(int)} (0.65) up to {@link #Q_SLOW} legs per second, down to
	 * {@link #DUTY_FAST} from {@link #Q_FAST} on (a flying trot: only the diagonal pair down, the swing gets half the cycle,
	 * so the same joints follow a cycle ~1.85 times faster; offline the top speed went from 1.8 m/s at 0.65 to 3 m/s; at
	 * 0.3 m/s duty 0.5 rocked 7.5°, hence only when fast). Other patterns: their own duty.
	 */
	public static double duty(int pattern, double speed, double leg) {
		if (pattern != TROT || !(leg > 0.0) || !Double.isFinite(speed)) {
			return duty(pattern);
		}
		double a = Math.max(0.0, Math.min(1.0, (speed / leg - Q_SLOW) / (Q_FAST - Q_SLOW)));
		return duty(pattern) + (DUTY_FAST - duty(pattern)) * a;
	}

	/** Phase offset of a leg: {@code front} = ahead of the legs' middle, {@code right} = right of it. */
	public static double phase(int pattern, boolean front, boolean right) {
		if (pattern == CRAWL) {
			return front ? (right ? 0.25 : 0.75) : (right ? 0.5 : 0.0);
		}
		return front == right ? 0.5 : 0.0;
	}

	/** Cycle length (s) for a body speed (m/s) with this stride: stance covers the stride, never under MIN_CYCLE. */
	public static double cycleSeconds(int pattern, double stride, double speed) {
		if (!(speed > 0.0)) {
			return Double.POSITIVE_INFINITY;
		}
		return Math.max(MIN_CYCLE, stride / (duty(pattern) * speed));
	}

	/** Foot target {x, y} relative to the hip at cycle position c. */
	public static double[] foot(int pattern, double c, double stride, double lift, double height) {
		return foot(pattern, duty(pattern), c, stride, lift, height);
	}

	/** As {@link #foot(int, double, double, double, double)} at this duty. */
	public static double[] foot(int pattern, double duty, double c, double stride, double lift, double height) {
		if (pattern == STAND || pattern == OFF || !(stride > 0.0)) {
			return new double[] {0.0, -height};
		}
		double t = c - Math.floor(c);
		if (t < duty) {
			return new double[] {stride * (0.5 - t / duty), -height};
		}
		double s = (t - duty) / (1.0 - duty), up = Math.sin(Math.PI * s);
		// m: the stance velocity per unit of swing. First HOLD / last HOLD_LAND of the swing: the foot keeps the stance
		// velocity (still in the ground's frame: straight up / down); between them a Hermite curve with those end slopes
		double m = -stride * (1.0 - duty) / duty, x;
		if (s < HOLD) {
			x = -0.5 * stride + m * s;
		} else if (s > 1.0 - HOLD_LAND) {
			x = 0.5 * stride + m * (s - 1.0);
		} else {
			double w = 1.0 - HOLD - HOLD_LAND, u = (s - HOLD) / w, u2 = u * u, u3 = u2 * u;
			double p0 = -0.5 * stride + m * HOLD, p1 = 0.5 * stride - m * HOLD_LAND;
			x = (2 * u3 - 3 * u2 + 1) * p0 + (u3 - 2 * u2 + u) * m * w + (-2 * u3 + 3 * u2) * p1 + (u3 - u2) * m * w;
		}
		return new double[] {x, -height + lift * up * up};
	}

	/**
	 * {thigh angle, knee bend} (degrees, not clamped) putting the foot at (x, y) from the hip: the thigh's angle from the
	 * leg's x axis, the shank's angle from the thigh (≤ 0: the knee bends forward). {@link LimbLeg#joints} turns them into
	 * joint pitches.
	 */
	public static double[] ik(double x, double y, double l1, double l2) {
		double r2 = x * x + y * y;
		double d = (r2 - l1 * l1 - l2 * l2) / (2.0 * l1 * l2);
		d = Math.max(-1.0, Math.min(1.0, d));
		double knee = -Math.acos(d);
		double hip = Math.atan2(y, x) - Math.atan2(l2 * Math.sin(knee), l1 + l2 * Math.cos(knee));
		return new double[] {Math.toDegrees(hip), Math.toDegrees(knee)};
	}

	/** Where {hip, knee} put the foot (x, y) from the hip (the IK's inverse; for tests and logs). */
	public static double[] fk(double hipDeg, double kneeDeg, double l1, double l2) {
		double a = Math.toRadians(hipDeg), b = Math.toRadians(hipDeg + kneeDeg);
		return new double[] {l1 * Math.cos(a) + l2 * Math.cos(b), l1 * Math.sin(a) + l2 * Math.sin(b)};
	}

	/** Stride / lift scale: up over the first cycle, down over the cycle after the stop (negative = not stopping). */
	public static double ramp(double ticks, double stopTicks, double cycleTicks) {
		if (!(Double.isFinite(cycleTicks) && cycleTicks > 0)) {
			return 0.0;
		}
		double up = Math.min(1.0, Math.max(0.0, ticks) / cycleTicks);
		double down = stopTicks < 0 ? 1.0 : Math.max(0.0, 1.0 - stopTicks / cycleTicks);
		return Math.min(up, down);
	}

	/** Stopped: a full cycle after the stop (the legs are standing again). */
	public static boolean stopped(double stopTicks, double cycleTicks) {
		return stopTicks >= 0 && !(stopTicks < cycleTicks);
	}

	/**
	 * Joint targets of a leg {@code ticks} after the walk started ({@code stopTicks} after it was told to stop, negative =
	 * not stopping): {pitch0, yaw0, pitch1, yaw1, 0...} for {@code joints} hinges. {@code cycleTicks} infinite / pattern
	 * STAND = standing; {@code direction} +1 for a leg facing the walking direction, −1 facing back; stride / lift / height
	 * in blocks ({@link LimbWalkPlan}).
	 */
	public static double[] targets(int pattern, double ticks, double stopTicks, double cycleTicks, double phase, int direction,
			double stride, double lift, double height, LimbLeg leg, int joints) {
		return targets(pattern, duty(pattern), ticks, stopTicks, cycleTicks, phase, direction, stride, lift, height, leg, joints);
	}

	/** As above at this duty (R1: the trot's by speed, {@link #duty(int, double, double)}). */
	public static double[] targets(int pattern, double duty, double ticks, double stopTicks, double cycleTicks, double phase, int direction,
			double stride, double lift, double height, LimbLeg leg, int joints) {
		boolean walking = pattern != STAND && pattern != OFF && Double.isFinite(cycleTicks) && cycleTicks > 0;
		double c = walking ? Math.max(0.0, ticks) / cycleTicks + phase : 0.0;
		double ramp = walking ? ramp(ticks, stopTicks, cycleTicks) : 0.0;
		double[] f = foot(walking ? pattern : STAND, duty, c, stride * ramp, lift * ramp, height);
		f[0] *= direction < 0 ? -1.0 : 1.0;
		double[] a = leg.joints(f[0], f[1]);
		double[] out = new double[2 * Math.max(1, joints)];
		out[0] = a[0];
		if (joints > 1) {
			out[2] = a[1];
		}
		return out;
	}

	/**
	 * Largest change of any joint target from one tick to the next over a whole cycle of full stride (degrees), sampled
	 * every quarter tick: what the servo has to follow at this cycle.
	 */
	public static double jointStep(int pattern, double duty, double cycleTicks, double stride, double lift, double height, LimbLeg leg) {
		double worst = 0.0;
		double[] prev = null;
		int n = (int) Math.ceil(cycleTicks * 4) + 4;
		for (int i = 0; i <= n; i++) {
			double t = i * 0.25;
			double[] a = targets(pattern, duty, t + 4.0 * cycleTicks, -1, cycleTicks, 0.0, 1, stride, lift, height, leg, 2);
			if (prev != null) {
				worst = Math.max(worst, Math.max(Math.abs(a[0] - prev[0]), Math.abs(a[2] - prev[2])) * 4.0);
			}
			prev = a;
		}
		return worst;
	}

	/**
	 * Ticks until a walk may start: the joints at {@code values} reach {@code targets} at {@code degPerSecond}, plus
	 * {@link #SETTLE_TICKS}.
	 */
	public static int startDelay(double[] values, double[] targets, double degPerSecond) {
		double most = 0.0;
		for (int i = 0; i < values.length && i < targets.length; i++) {
			if (Double.isFinite(values[i]) && Double.isFinite(targets[i])) {
				most = Math.max(most, Math.abs(targets[i] - values[i]));
			}
		}
		return (int) Math.ceil(most / (Math.max(1.0e-3, degPerSecond) / 20.0)) + SETTLE_TICKS;
	}
}
