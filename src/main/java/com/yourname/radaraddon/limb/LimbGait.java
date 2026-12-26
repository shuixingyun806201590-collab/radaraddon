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
	/**
	 * R3: the slow trot's duty (a walking trot: all four feet down most of the cycle), blended in from {@link #Q_CREEP}
	 * legs per second down to {@link #Q_CREEP_FULL}. At 0.65 only the diagonal pair stands 70% of the cycle: real client
	 * at 0.1 m/s (2.4 s cycle, 0.84 s on the diagonal), the body rolled about the diagonal, the landing legs could push
	 * at most LimbAdapt#PRESS into the ground and kept the roll, and it grew cycle by cycle to 10-15° (one side's feet
	 * off the ground). 0.8: the diagonal alone 0.48 s, four feet down 60% of the cycle.
	 */
	public static final double DUTY_SLOW = 0.8, Q_CREEP = 0.05, Q_CREEP_FULL = 0.025;
	/**
	 * R3b (user 11-17 「他最快必须跑到80km/h」): the sprint, blended in from {@link #Q_RUN} legs per second (just over R1's
	 * 5 m/s top on a 6-block leg: every walk up to it keeps its plan) to {@link #Q_SPRINT} (its top: 24 m/s on 6-block
	 * legs): the longest stride up to {@link #STRIDE_SPRINT} of the leg, the joints planned up to LimbJoints#PLAN_SPRINT,
	 * the speed changing at {@link #ACCEL_SPRINT} above the run. The trot keeps {@link #DUTY_FAST}: real client, a flying
	 * trot (0.4) at 23 m/s leaned up to 8.5° where it came up to speed, at 0.5 2-3° (offline both ran). The stride alone at
	 * a long cycle made 5 m/s a 1.6 s lope (R1: 0.4 of the leg pitched the body 7-9°), hence the cycle shortens first (R1)
	 * and the stride grows only past the run.
	 */
	public static final double Q_RUN = 0.85, Q_SPRINT = 4.0, STRIDE_SPRINT = 0.75, ACCEL_SPRINT = 3.0;
	/** Share of the swing at lift-off / at landing the foot stands still in the ground's frame (only rises / sinks). */
	public static final double HOLD = 0.12, HOLD_LAND = 0.2;
	/** R2: the swing's lift profile, sin<sup>p</sup>(π·s): plain, over an obstacle (LimbAdapt#lift). */
	public static final double LIFT_POWER = 2.0, LIFT_POWER_OBSTACLE = 1.0;
	/**
	 * Longest stride (share of the leg) a fast walk takes (offline at 0.4: the body pitched 7–9° on the diagonal pair and
	 * the feet slipped 9–12 m/s at the top speed; 0.3: 2.8°, 2.2 m/s).
	 */
	public static final double STRIDE_MAX = 0.3;
	/** Extra lift (share of LIFT) a fully fast trot takes: more clearance for the swinging feet. */
	public static final double LIFT_FAST = 0.5;
	/** Most a joint target may move in one tick (degrees) in a walk's plan: the planned joint speed / 20 per tick, kept a tenth below. */
	public static final double JOINT_TICK_MAX = 0.9 * LimbJoints.PLAN_SPEED / 20.0;
	/**
	 * R2: the most a walk speeds up / slows down (m/s²): the stride grows over {@link #rampTicks} - at least a cycle, longer
	 * when fast (offline at 5 m/s: grown over one 0.72 s cycle the body pitched 12° and yawed 8° and overshot to 7 m/s;
	 * steady at 5 m/s it rode within 1°).
	 */
	public static final double ACCEL = 1.5;
	/** Ticks a walk waits after the legs could stand (the body stops bouncing). */
	public static final int SETTLE_TICKS = 20;
	/** Joint speeds (deg/s): standing / settling, walking (R3b: a sprint's servos faster, {@link #walkSpeed}). */
	public static final double STAND_SPEED = 20.0, WALK_SPEED = LimbJoints.SPEED_MAX;
	/**
	 * R3g: joint speed (deg/s) back to 0 once a body lying down is down (LimbBaseBlockEntity#lieDown: the feet are off, nothing
	 * pushes). Lying down by joints instead (every joint straight back to 0, the feet on) an arched leg first lifted the body,
	 * then left its feet in the air: it fell onto the lost corner (LimbPose#LIE_RATE).
	 */
	public static final double LIE_SPEED = 2.0 * STAND_SPEED;

	private LimbGait() {}

	public static double duty(int pattern) {
		return pattern == CRAWL ? 0.8 : 0.65;
	}

	/** R3d: the number of turns in a crawl's cycle on {@code legs} legs lifting {@code together} at a time (LimbSupport#together). */
	public static int waveTurns(int legs, int together) {
		int k = Math.max(1, together);
		return (Math.max(1, legs) + k - 1) / k;
	}

	/**
	 * R3d: a crawl's duty on {@code legs} legs lifting {@code together} at a time - each turn's legs up for 0.8 of the turn:
	 * 1 − 0.8 / turns (four legs: {@link #duty(int)}'s 0.8; six one at a time 0.87, in mirror pairs 0.73; eight in pairs 0.8).
	 */
	public static double waveDuty(int legs, int together) {
		return legs <= 4 ? duty(CRAWL) : 1.0 - 0.8 / waveTurns(legs, together);
	}

	/**
	 * R1: the trot's duty by speed - {@link #duty(int)} (0.65) up to {@link #Q_SLOW} legs per second, down to
	 * {@link #DUTY_FAST} from {@link #Q_FAST} on (a flying trot: only the diagonal pair down, the swing gets half the cycle,
	 * so the same joints follow a cycle ~1.85 times faster; offline the top speed went from 1.8 m/s at 0.65 to 3 m/s; at
	 * 0.3 m/s duty 0.5 rocked 7.5°, hence only when fast). R3: up to {@link #DUTY_SLOW} when slow. Other patterns: their
	 * own duty.
	 */
	public static double duty(int pattern, double speed, double leg) {
		if (pattern != TROT || !(leg > 0.0) || !Double.isFinite(speed)) {
			return duty(pattern);
		}
		double q = speed / leg;
		double a = Math.max(0.0, Math.min(1.0, (q - Q_SLOW) / (Q_FAST - Q_SLOW)));
		double c = Math.max(0.0, Math.min(1.0, (Q_CREEP - q) / (Q_CREEP - Q_CREEP_FULL)));
		return duty(pattern) + (DUTY_FAST - duty(pattern)) * a + (DUTY_SLOW - duty(pattern)) * c;
	}

	/** R3b: how far (0..1) a walk at {@code speed} m/s on legs {@code leg} long is into the sprint ({@link #Q_RUN} .. {@link #Q_SPRINT}). */
	public static double sprint(double speed, double leg) {
		if (!(leg > 0.0) || !Double.isFinite(speed)) {
			return 0.0;
		}
		return Math.max(0.0, Math.min(1.0, (Math.abs(speed) / leg - Q_RUN) / (Q_SPRINT - Q_RUN)));
	}

	/** R3b: the longest stride (share of the leg) of a walk at {@code speed} on legs {@code leg} long. */
	public static double strideMax(double speed, double leg) {
		return STRIDE_MAX + (STRIDE_SPRINT - STRIDE_MAX) * sprint(speed, leg);
	}

	/** R3b: the most a joint target may move in a tick (degrees) in the plan of a walk at {@code speed} on legs {@code leg} long. */
	public static double jointTickMax(double speed, double leg) {
		return 0.9 * LimbJoints.planSpeed(sprint(speed, leg)) / 20.0;
	}

	/** R3b: the servo speed (deg/s) of a walking leg {@code leg} long in gait {@code g}: {@link #WALK_SPEED}, a sprint's faster. */
	public static double walkSpeed(LimbGaitParams g, LimbLeg leg) {
		return LimbJoints.servoSpeed(leg == null ? 0.0 : sprint(g.speed, leg.size()));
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
		return foot(pattern, duty, c, stride, lift, height, Double.NaN);
	}

	/**
	 * R2: as above; a swing comes down from {@code heightFrom} (NaN = height) to {@code height} (uneven ground), the change
	 * eased over the swing. A negative stride runs the foot the other way (a leg turning the body).
	 */
	public static double[] foot(int pattern, double duty, double c, double stride, double lift, double height, double heightFrom) {
		return foot(pattern, duty, c, stride, lift, height, heightFrom, LIFT_POWER);
	}

	/**
	 * R2: as above; the swing's lift profile sin<sup>{@code power}</sup>(π·s) ({@link #LIFT_POWER}: the plain swing;
	 * {@link #LIFT_POWER_OBSTACLE}: over an obstacle the foot rises sooner and comes down later - up first, then across).
	 */
	public static double[] foot(int pattern, double duty, double c, double stride, double lift, double height, double heightFrom, double power) {
		return foot(pattern, duty, c, stride, lift, height, heightFrom, power, 0.0, 0.0);
	}

	/**
	 * R2: as above, the foothold moved {@code shift} along the foot's path (blocks, + forward; LimbAdapt#foothold): the
	 * stance runs from stride / 2 + shift to −stride / 2 + shift, the swing comes from where the last stance left it
	 * ({@code shiftFrom}).
	 */
	public static double[] foot(int pattern, double duty, double c, double stride, double lift, double height, double heightFrom, double power,
			double shift, double shiftFrom) {
		if (pattern == STAND || pattern == OFF || !(Math.abs(stride) > 0.0)) {
			return new double[] {0.0, -height};
		}
		return path(duty, c, stride, lift, height, heightFrom, power, shift, shiftFrom);
	}

	/**
	 * The walking foot's path as {@link #foot(int, double, double, double, double, double, double, double, double, double)}
	 * at any stride (R3f: a stride of nothing still steps - a turn on the spot steps in place before it turns).
	 */
	static double[] path(double duty, double c, double stride, double lift, double height, double heightFrom, double power, double shift,
			double shiftFrom) {
		double sh = Double.isFinite(shift) ? shift : 0.0, shFrom = Double.isFinite(shiftFrom) ? shiftFrom : sh;
		double t = c - Math.floor(c);
		if (t < duty) {
			return new double[] {stride * (0.5 - t / duty) + sh, -height};
		}
		double s = (t - duty) / (1.0 - duty), up = Math.pow(Math.max(0.0, Math.sin(Math.PI * s)), 0.5 * (power > 0.0 ? power : LIFT_POWER));
		double from = Double.isFinite(heightFrom) ? heightFrom : height, ease = s * s * (3.0 - 2.0 * s);
		double base = from + (height - from) * ease;
		// m: the stance velocity per unit of swing. First HOLD / last HOLD_LAND of the swing: the foot keeps the stance
		// velocity (still in the ground's frame: straight up / down); between them a Hermite curve with those end slopes
		double m = -stride * (1.0 - duty) / duty, x;
		if (s < HOLD) {
			x = -0.5 * stride + shFrom + m * s;
		} else if (s > 1.0 - HOLD_LAND) {
			x = 0.5 * stride + sh + m * (s - 1.0);
		} else {
			double w = 1.0 - HOLD - HOLD_LAND, u = (s - HOLD) / w, u2 = u * u, u3 = u2 * u;
			double p0 = -0.5 * stride + shFrom + m * HOLD, p1 = 0.5 * stride + sh - m * HOLD_LAND;
			x = (2 * u3 - 3 * u2 + 1) * p0 + (u3 - 2 * u2 + u) * m * w + (-2 * u3 + 3 * u2) * p1 + (u3 - u2) * m * w;
		}
		return new double[] {x, -base + lift * up * up};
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

	/** Stride / lift scale: up over {@code rampTicks} after the start, down over as long after the stop (negative = not stopping). */
	public static double ramp(double ticks, double stopTicks, double rampTicks) {
		if (!(Double.isFinite(rampTicks) && rampTicks > 0)) {
			return 0.0;
		}
		double up = Math.min(1.0, Math.max(0.0, ticks) / rampTicks);
		double down = stopTicks < 0 ? 1.0 : Math.max(0.0, 1.0 - stopTicks / rampTicks);
		return Math.min(up, down);
	}

	/**
	 * R2: a gait's ramp {@code ticks} into it, {@code stopTicks} after its stop (negative = not stopping): {@link #ramp(double,
	 * double, double)} over LimbGaitParams#rampTicks; R3f: a turn on the spot up over half of it (a cycle, LimbWalkPlan#spin),
	 * down over all of it (two: its feet step back in, {@link #spinRamp}).
	 */
	public static double ramp(LimbGaitParams g, double ticks, double stopTicks) {
		if (g.spinMax > 0.0 && Double.isFinite(g.rampTicks) && g.rampTicks > 0.0) {
			double up = Math.min(1.0, Math.max(0.0, ticks) / (0.5 * g.rampTicks));
			double down = stopTicks < 0 ? 1.0 : Math.max(0.0, 1.0 - stopTicks / g.rampTicks);
			return Math.min(up, down);
		}
		return ramp(ticks, stopTicks, g.rampTicks);
	}

	/**
	 * LIMB-5: the driver's throttle (LimbGaitParams#throttle) within 0..1; 1 when not set (x 1.0: a commanded walk's stride
	 * bit for bit). LimbLegControl#steer scales the stride by it.
	 */
	public static double throttle(LimbGaitParams g) {
		return Double.isFinite(g.throttle) ? Math.max(0.0, Math.min(1.0, g.throttle)) : 1.0;
	}

	/** Stopped: the ramp's length after the stop (the legs are standing again). */
	public static boolean stopped(double stopTicks, double rampTicks) {
		return stopTicks >= 0 && !(stopTicks < rampTicks);
	}

	/** R2: ticks a walk at {@code speed} (m/s) with this cycle takes to start / stop: a cycle, or what {@link #ACCEL} allows. */
	public static double rampTicks(double cycleTicks, double speed) {
		return Math.max(cycleTicks, Double.isFinite(speed) ? 20.0 * Math.abs(speed) / ACCEL : 0.0);
	}

	/**
	 * R3b: as above on legs {@code leg} long: up to the run ({@link #Q_RUN} legs per second) at {@link #ACCEL}, the rest at
	 * {@link #ACCEL_SPRINT} (23 m/s on 6-block legs: 9 s, not 15). The same below the run.
	 */
	public static double rampTicks(double cycleTicks, double speed, double leg) {
		if (!(leg > 0.0) || !Double.isFinite(speed)) {
			return rampTicks(cycleTicks, speed);
		}
		double v = Math.abs(speed), run = Math.min(v, Q_RUN * leg);
		return Math.max(cycleTicks, 20.0 * (run / ACCEL + (v - run) / ACCEL_SPRINT));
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

	/** As above at this duty (R1: the trot's by speed, {@link #duty(int, double, double)}); the ramp takes a cycle. */
	public static double[] targets(int pattern, double duty, double ticks, double stopTicks, double cycleTicks, double phase, int direction,
			double stride, double lift, double height, LimbLeg leg, int joints) {
		LimbGaitParams g = new LimbGaitParams();
		g.pattern = pattern;
		g.duty = duty;
		g.cycleTicks = cycleTicks;
		g.rampTicks = cycleTicks;
		g.phase = phase;
		g.dir = direction;
		g.stride = stride;
		g.lift = lift;
		g.height = height;
		g.upright = 0.0;   // R2's leg: knee and ankle bent alike, the foot under the hip
		g.uprightStand = 0.0;
		return targets(g, ticks, stopTicks, leg, joints);
	}

	/**
	 * R2: joint targets of a leg with gait {@code g}, {@code ticks} after the walk started ({@code stopTicks} after the stop,
	 * negative = not stopping): {hip pitch, hip yaw ({@link LimbGaitParams#yaw}), knee pitch, 0, 0...}.
	 */
	public static double[] targets(LimbGaitParams g, double ticks, double stopTicks, LimbLeg leg, int joints) {
		boolean walking = g.pattern != STAND && g.pattern != OFF && Double.isFinite(g.cycleTicks) && g.cycleTicks > 0;
		double c = walking ? Math.max(0.0, ticks) / g.cycleTicks + g.phase : 0.0;
		double ramp = walking ? ramp(g, ticks, stopTicks) : 0.0;
		if (walking && g.spinMax > 0.0) {
			return spinTargets(g, ticks, stopTicks, c, ramp, leg, joints);
		}
		double lean = walking && Double.isFinite(g.lean) ? g.lean * ramp : 0.0;
		double[] f = foot(walking ? g.pattern : STAND, g.duty, c, g.stride * ramp, g.lift * ramp, g.height, walking ? g.heightFrom : Double.NaN,
				g.liftPower, walking ? g.shift * ramp + lean : 0.0, walking ? g.shiftFrom * ramp + lean : 0.0);
		// R3c: a pitched body's feet run along the ground, not along the body (offline nose down 8 deg at 5 m/s: the front feet
		// came down 0.13 short of where they landed, at 8 m/s, slipped 6 m/s and rolled the trot 2-4 deg), and stay where
		// they stand while it pitches (walk frame, standing too)
		f[1] -= (Double.isFinite(g.pitch) ? g.pitch : 0.0) * f[0];
		f[0] += Double.isFinite(g.pitchLean) ? g.pitchLean : 0.0;
		f[0] *= g.dir < 0 ? -1.0 : 1.0;
		// R3: the foot out from under the hip (every pattern), the foot link's posture going from the stand's to the walk's over the ramp
		double stand = Double.isFinite(g.out) ? g.out : 0.0;
		double path = walking ? LimbKinematics.clamp(g.yaw * ramp, LimbKinematics.YAW_MAX) : 0.0;
		double[] turned = g.mountTurn() == 0.0 ? turnAbout(f[0] + stand, stand, path, TURN_OUT_FREE * leg.size())
				: mountedStep(f[0], stand, path - g.mountTurn());
		f[0] = turned[0];
		// R3i: standing over the feet a lost leg left (LimbWalkPlan#standShift): the foot held off its stand point - along its
		// facing, and across by the hip's yaw
		double yawOut = turned[1];
		if (!walking && (g.holdAlong != 0.0 || g.holdSide != 0.0)) {
			f[0] += g.holdAlong;
			if (g.holdSide != 0.0) {
				yawOut = LimbKinematics.clamp(Math.toDegrees(Math.atan2(g.holdSide, f[0])), LimbKinematics.YAW_MAX);
				f[0] = Math.hypot(f[0], g.holdSide);
			}
		}
		// never quite straight: a target past REACH_TARGET of the leg comes in along its line from the hip (the knee turns
		// fastest as the leg straightens - offline a foot out from under the hip stood at 5.7 of a 6 leg, the knee jumping 0 to 56°)
		double d = Math.hypot(f[0], f[1]), dMax = REACH_TARGET * leg.length();
		if (d > dMax) {
			f[0] *= dMax / d;
			f[1] *= dMax / d;
		}
		double swing = walking ? ((c % 1.0 + 1.0) % 1.0 - g.duty) / (1.0 - g.duty) : Double.NaN;
		double[] a = leg.joints(f[0], f[1], tucked(posture(g, walking, ramp), swing, g.lift * ramp, g.liftPower));
		double[] out = new double[2 * Math.max(1, joints)];
		out[0] = a[0];
		out[1] = yawOut;
		if (joints > 1) {
			out[2] = a[1];
		}
		if (joints > 2 && a.length > 2) {
			out[4] = a[2];
		}
		return out;
	}

	/**
	 * R3f: a turn on the spot's joint targets at cycle position {@code c}, {@code ramp} into the walk (as
	 * {@link #targets(LimbGaitParams, double, double, LimbLeg, int)}: the foot link's posture, its tuck, the reach clamp).
	 */
	static double[] spinTargets(LimbGaitParams g, double ticks, double stopTicks, double c, double ramp, LimbLeg leg, int joints) {
		// the feet go out to LimbGaitParams#spinOut (and back) in their swings: as far as the ramp was where this stance
		// landed / where the next lands
		double t = c - Math.floor(c), landPrev = ticks - t * g.cycleTicks, landNext = landPrev + g.cycleTicks;
		// stopping, the arcs are gone after the first half of the ramp down (a cycle): the body stops turning, the feet step
		// back in over the second
		double arc = stopTicks >= 0.0 && g.rampTicks > 0.0 ? Math.min(ramp, Math.max(0.0, 1.0 - stopTicks / (0.5 * g.rampTicks))) : ramp;
		double[] f = spinFoot(g, c, ramp, arc, spinRamp(g, ticks, stopTicks, landPrev), spinRamp(g, ticks, stopTicks, landNext));
		double d = Math.hypot(f[0], f[1]), dMax = REACH_TARGET * leg.length();
		if (d > dMax) {
			f[0] *= dMax / d;
			f[1] *= dMax / d;
		}
		double swing = ((c % 1.0 + 1.0) % 1.0 - g.duty) / (1.0 - g.duty);
		double[] a = leg.joints(f[0], f[1], tucked(posture(g, true, ramp), swing, g.lift * ramp, g.liftPower));
		double[] out = new double[2 * Math.max(1, joints)];
		out[0] = a[0];
		out[1] = f[2];
		if (joints > 1) {
			out[2] = a[1];
		}
		if (joints > 2 && a.length > 2) {
			out[4] = a[2];
		}
		return out;
	}

	/**
	 * R3f (user 11-17 「原地转向 大概要是15秒左右就能转360°」): {the foot's place along the leg (blocks from the hip), its
	 * height (blocks, − down), hip yaw (degrees)} of a leg turning the body on the spot at {@link LimbGaitParams#spin} deg/s:
	 * the foot stands where it stands still ({@code out} along its facing) and runs, down, along its arc about the hips'
	 * centroid - over a stance the body turns {@code spin}·duty·cycle, the foot back by that much - and swings back over
	 * it (the walk's swing, {@link #path}). The hip yaw points the leg at the foot (within {@link LimbKinematics#YAW_MAX}:
	 * past it the foot's place is the arc's point projected on the leg turned that far - it slips the rest). A walk's
	 * straight stride along a yawed leg turns no body on the spot: a foot out at a corner has to run ~45° off its facing,
	 * the yaw gives 20° (R3 offline: 0.05 m/s turning 24 deg/s asked, 19° in 19 s).
	 */
	public static double[] spinFoot(LimbGaitParams g, double c, double ramp) {
		return spinFoot(g, c, ramp, ramp, ramp, ramp);
	}

	/**
	 * R3f: how far out (0..1 of LimbGaitParams#spinOut) a turning-on-the-spot foot stands that lands at tick {@code at} of a
	 * walk now {@code ticks} in ({@code stopTicks} after its stop; negative = not stopping): the second half of the ramp
	 * ({@link #ramp(LimbGaitParams, double, double)}) - over a stop every foot lands once more after it is back to nothing,
	 * at the stand's place (offline, out to the end of a one-cycle stop, the stand dragged two feet in and the body turned
	 * on 22° standing).
	 */
	static double spinRamp(LimbGaitParams g, double ticks, double stopTicks, double at) {
		return Math.max(0.0, 2.0 * ramp(g, at, stopTicks >= 0.0 ? stopTicks + (at - ticks) : -1.0) - 1.0);
	}

	/**
	 * R3f: as {@link #spinFoot(LimbGaitParams, double, double)}, its arcs {@code arc} of the way to the full (the ramp, or less
	 * stopping), the foot {@code rampFrom} (this stance / the swing's start) and {@code rampTo} (the swing's end) of the way out
	 * to {@link LimbGaitParams#spinOut}.
	 */
	public static double[] spinFoot(LimbGaitParams g, double c, double ramp, double arc, double rampFrom, double rampTo) {
		double turn = Math.toRadians(Double.isFinite(g.spin) ? g.spin : 0.0) * g.duty * g.cycleTicks / 20.0 * arc;
		if (!Double.isFinite(turn)) {
			turn = 0.0;
		}
		double[] f = path(g.duty, c, turn, g.lift * ramp, g.height, g.heightFrom, g.liftPower, 0.0, 0.0);
		double t = c - Math.floor(c), duty = g.duty, extra = Double.isFinite(g.spinOut) ? g.spinOut : 0.0;
		double outFrom = extra * rampFrom, outTo = extra * rampTo;
		// the foothold (LimbAdapt#foothold, blocks along the arc at the landing) as an angle on the arc: this stance's, the last's
		double shFrom = (Double.isFinite(g.shiftFrom) ? g.shiftFrom : 0.0) * ramp / spinRadius(g, outFrom);
		double sh = (Double.isFinite(g.shift) ? g.shift : 0.0) * ramp, shStance = sh / spinRadius(g, outFrom), shTo = sh / spinRadius(g, outTo);
		double[] p;
		if (t < duty || turn == 0.0 && outFrom == outTo && shFrom == shTo) {
			p = spinPlace(g, f[0] + (t < duty ? shStance : 0.0), ramp, outFrom);
		} else {
			// the swing in the leg's own terms (place along it, yaw): from where the stance left it to where the next one
			// starts, the walk's swing (holds at the stance's speed, a Hermite between). Along the arc instead, a foot whose
			// arc runs past the yaw's reach at both ends flips its yaw ±20° in a tick or two as it passes the hip's line
			// (offline 24 deg/s: 90 deg a tick, the servo 10° behind, the foot landing at 10 m/s)
			double s = (t - duty) / (1.0 - duty), half = 0.5 * turn, m = -turn * (1.0 - duty) / duty, e = 1.0e-5;
			double[] a0 = spinPlace(g, -half + shFrom, ramp, outFrom), a1 = spinPlace(g, half + shTo, ramp, outTo);
			double[] v0 = spinRate(g, -half + shFrom, ramp, outFrom, e, m), v1 = spinRate(g, half + shTo, ramp, outTo, e, m);
			p = new double[3];
			for (int k = 0; k < 3; k++) {
				if (s < HOLD) {
					p[k] = a0[k] + v0[k] * s;
				} else if (s > 1.0 - HOLD_LAND) {
					p[k] = a1[k] + v1[k] * (s - 1.0);
				} else {
					double w = 1.0 - HOLD - HOLD_LAND, u = (s - HOLD) / w, u2 = u * u, u3 = u2 * u;
					double p0 = a0[k] + v0[k] * HOLD, p1 = a1[k] - v1[k] * HOLD_LAND;
					p[k] = (2 * u3 - 3 * u2 + 1) * p0 + (u3 - 2 * u2 + u) * v0[k] * w + (-2 * u3 + 3 * u2) * p1 + (u3 - u2) * v1[k] * w;
				}
			}
		}
		// R3c: the path tilts with the body's pitch (the foot's way along the walk from where it stands)
		double y = f[1] - (Double.isFinite(g.pitch) ? g.pitch : 0.0) * p[2];
		return new double[] {p[0], y, LimbKinematics.clamp(p[1], LimbKinematics.YAW_MAX)};
	}

	/**
	 * R3f: {place along the leg, hip yaw (degrees), the foot's way along the walk from where it stands (blocks)} of a
	 * turning-on-the-spot foot at angle {@code th} (radians, clockwise from above) on its arc about the hips' centroid.
	 */
	static double[] spinPlace(LimbGaitParams g, double th, double ramp, double extra) {
		double s = g.dir < 0 ? -1.0 : 1.0, out = (Double.isFinite(g.out) ? g.out : 0.0) + extra;
		double ca = Double.isFinite(g.spinAlong) ? g.spinAlong : 0.0, cr = Double.isFinite(g.spinSide) ? g.spinSide : 0.0;
		double nf = g.along + s * out * g.mountCos(), nr = g.side + s * out * g.mountSin(), cs = Math.cos(th), sn = Math.sin(th);
		double vf = nf - ca, vr = nr - cr;
		// the foot's place (walk frame, from the hips' centroid): that turned θ clockwise from above about the centre of mass
		double ff = ca + vf * cs - vr * sn, fr = cr + vf * sn + vr * cs;
		double lean = (Double.isFinite(g.lean) ? g.lean * ramp : 0.0) + (Double.isFinite(g.pitchLean) ? g.pitchLean : 0.0);
		double pf = ff - g.along + lean, pr = fr - g.side;
		if (g.mountTurn() != 0.0) {
			double forward = pf * g.mountCos() + pr * g.mountSin();
			pr = pr * g.mountCos() - pf * g.mountSin();
			pf = forward;
		}
		double yaw = 0.0;
		if (Math.hypot(pf, pr) > 1.0e-9) {
			yaw = Math.toDegrees(Math.atan2(pr, pf));
			yaw = yaw > 90.0 ? yaw - 180.0 : yaw < -90.0 ? yaw + 180.0 : yaw;   // the leg's line, either way along it
		}
		yaw = LimbKinematics.clamp(yaw, LimbKinematics.YAW_MAX);
		double a = Math.toRadians(yaw), along = pf * Math.cos(a) + pr * Math.sin(a);
		return new double[] {s * along, yaw, ff - nf + lean};
	}

	/**
	 * R3f: where a turning-on-the-spot foot comes down, from its hip in the walk frame, which way its arc runs on there and
	 * which way is out from the centre of mass {forward, right, arc forward, arc right, out forward, out right} (blocks,
	 * units): the start of its next stance on its arc, out as far as {@code ramp} takes it, before its foothold (the ground is
	 * sampled there along the arc, LimbGroundProbe; the foothold moves it along the arc, LimbLegControl#landingHeld).
	 */
	public static double[] spinLanding(LimbGaitParams g, double ramp) {
		return spinLanding(g, ramp, 0.0);
	}

	/**
	 * R3f: as {@link #spinLanding(LimbGaitParams, double)} where the body will have turned by then - {@code secondsLeft}
	 * until the swing lands at {@link LimbGaitParams#spin} (in the body's frame now: on along the arc by that much; a
	 * walk's caller adds the body's speed times the same). Sampled where the body was, a 6-block foot's ground was 0.8
	 * off at 30 deg/s.
	 */
	public static double[] spinLanding(LimbGaitParams g, double ramp, double secondsLeft) {
		double rate = Math.toRadians(Double.isFinite(g.spin) ? g.spin : 0.0), turn = rate * g.duty * g.cycleTicks / 20.0 * ramp;
		double ahead = Double.isFinite(secondsLeft) && secondsLeft > 0.0 ? rate * secondsLeft : 0.0;
		double th = (Double.isFinite(turn) ? 0.5 * turn : 0.0) + (Double.isFinite(ahead) ? ahead : 0.0);
		double extra = (Double.isFinite(g.spinOut) ? g.spinOut : 0.0) * ramp;
		double[] p = spinPlace(g, th, ramp, extra);
		double along = (g.dir < 0 ? -1.0 : 1.0) * p[0], a = Math.toRadians(p[1] + g.mountTurn());
		// the arc's way on (θ growing) at the landing - the foot's place from the centre of mass turned a further 90° - and
		// out from the centre of mass there
		double[] v = spinFromPivot(g, extra);
		double cs = Math.cos(th), sn = Math.sin(th), vf = v[0] * cs - v[1] * sn, vr = v[0] * sn + v[1] * cs, r = Math.hypot(vf, vr);
		return r > 1.0e-9 ? new double[] {along * Math.cos(a), along * Math.sin(a), -vr / r, vf / r, vf / r, vr / r}
				: new double[] {along * Math.cos(a), along * Math.sin(a), 1.0, 0.0, 0.0, 1.0};
	}

	/** R3f: where a turning-on-the-spot foot stands ({@code extra} further out) from the centre of mass, walk frame. */
	static double[] spinFromPivot(LimbGaitParams g, double extra) {
		double s = g.dir < 0 ? -1.0 : 1.0, out = (Double.isFinite(g.out) ? g.out : 0.0) + extra;
		double ca = Double.isFinite(g.spinAlong) ? g.spinAlong : 0.0, cr = Double.isFinite(g.spinSide) ? g.spinSide : 0.0;
		return new double[] {g.along + s * out * g.mountCos() - ca, g.side + s * out * g.mountSin() - cr};
	}

	/** R3f: how far (blocks, at least a tenth) a turning-on-the-spot foot stands from the centre of mass. */
	static double spinRadius(LimbGaitParams g, double extra) {
		double[] v = spinFromPivot(g, extra);
		return Math.max(0.1, Math.hypot(v[0], v[1]));
	}

	/** R3f: how fast {@link #spinPlace} changes per unit of swing at angle {@code th} (the stance's θ per swing: {@code m}). */
	private static double[] spinRate(LimbGaitParams g, double th, double ramp, double extra, double e, double m) {
		double[] a = spinPlace(g, th + e, ramp, extra), b = spinPlace(g, th - e, ramp, extra);
		return new double[] {(a[0] - b[0]) / (2 * e) * m, (a[1] - b[1]) / (2 * e) * m, (a[2] - b[2]) / (2 * e) * m};
	}

	/** A diagonal leg stands out along its own axis, then tracks the shared stride using only relative hip yaw. */
	static double[] mountedStep(double step, double out, double pathFromLeg) {
		double a = Math.toRadians(pathFromLeg), x = out + step * Math.cos(a), y = step * Math.sin(a);
		double yaw = Math.toDegrees(Math.atan2(y, x));
		yaw = yaw > 90.0 ? yaw - 180.0 : yaw < -90.0 ? yaw + 180.0 : yaw;
		yaw = LimbKinematics.clamp(yaw, LimbKinematics.YAW_MAX);
		double b = Math.toRadians(yaw);
		return new double[] {x * Math.cos(b) + y * Math.sin(b), yaw};
	}

	/**
	 * R3e: {the foot's place along the leg (blocks from the hip), hip yaw (degrees)} for a foot {@code x} along its leg
	 * that stands {@code out} from under the hip, walking along a path turned {@code yaw} (LimbGaitParams#yaw): the leg
	 * turns about its hip with the foot up to {@code free} out (every walker before R3e: its feet at most 0.6 of a 6-block
	 * leg out, a tenth of its size), the path running through the rest of how far it stands out - the hip yaw then
	 * follows the foot along it, within {@link LimbKinematics#YAW_MAX}. Turning the leg about its hip as a whole swung
	 * every foot standing out sideways by out·sin(yaw), all to the same side - the trot's diagonals off the centre of
	 * mass (offline an arched 2/3/5 leg's feet 1.9 out: rolled over in a 5°/s turn; three-link legs 2.3 out the same; the
	 * whole of out turned about the foot: the octopod's tight turn 66° of 80, the forest 25.5° - the old legs keep theirs).
	 * A foot coming in toward the hip's line turns back to the hip's way (from three quarters of {@code out} in to a
	 * quarter: the hip cannot put a foot beside it).
	 */
	public static double[] turnAbout(double x, double out, double yaw, double free) {
		double far = out - Math.max(0.0, free);
		if (!(far > 0.0) || yaw == 0.0) {
			return new double[] {x, yaw};
		}
		double s = x - far, a = Math.toRadians(yaw), px = far + s * Math.cos(a), py = s * Math.sin(a);
		double w = Math.max(0.0, Math.min(1.0, (px / out - 0.25) / 0.5));
		if (!(w > 0.0)) {
			return new double[] {x, yaw};
		}
		double yawAbout = LimbKinematics.clamp(Math.toDegrees(Math.atan2(py, px)), LimbKinematics.YAW_MAX);
		// along the leg turned that way: the foot's place projected on it (the yaw's clamp leaves the rest to slip, as ever)
		double b = Math.toRadians(yawAbout), xAbout = px * Math.cos(b) + py * Math.sin(b);
		return new double[] {w * xAbout + (1.0 - w) * x, w * yawAbout + (1.0 - w) * yaw};
	}

	/**
	 * R3: a swinging foot tucks its link back toward knee and ankle bent alike as it rises (the posture times
	 * 1 − min(1, lift / TUCK)·(how far up it is, 0..1, the swing's own lift profile)): back where it was at lift-off and
	 * touch-down, folded as it rises over an obstacle (a sin¹ swing rises at once) - an
	 * upright foot link folds slowly (offline over a 1.6 lift: 870 deg/s upright 0.8, 360 tucked at posture 0.6).
	 */
	public static final double TUCK = 1.5;

	/** R3: the farthest a foot target lies from the hip (share of the leg's length). */
	public static final double REACH_TARGET = 0.97;
	/** R3e: how far out of its size a foot may stand and still turn with its hip (LimbGait#turnAbout). */
	public static final double TURN_OUT_FREE = 0.11;

	/** R3: the foot link's posture this tick (LimbLeg#joints): the stand's, going to the walk's over the ramp. */
	public static double posture(LimbGaitParams g, boolean walking, double ramp) {
		double st = Double.isFinite(g.uprightStand) ? g.uprightStand : 0.0, w = Double.isFinite(g.upright) ? g.upright : 0.0;
		return walking ? st + (w - st) * Math.max(0.0, Math.min(1.0, ramp)) : st;
	}

	/**
	 * R3: {@link #posture} tucked by a swing at {@code swing} (0..1 of it; NaN / outside = standing on the foot), lift
	 * {@code lift}, its profile's {@code power} ({@link #LIFT_POWER} / {@link #LIFT_POWER_OBSTACLE}, as {@link #foot}).
	 */
	public static double tucked(double posture, double swing, double lift, double power) {
		if (!(swing > 0.0 && swing < 1.0) || !(lift > 0.0)) {
			return posture;
		}
		double up = Math.pow(Math.max(0.0, Math.sin(Math.PI * swing)), 0.5 * (power > 0.0 ? power : LIFT_POWER));
		return posture * (1.0 - Math.min(1.0, lift / TUCK) * up);
	}

	/**
	 * Largest change of any joint target from one tick to the next over a whole cycle of full stride (degrees), sampled
	 * every quarter tick: what the servo has to follow at this cycle.
	 */
	public static double jointStep(int pattern, double duty, double cycleTicks, double stride, double lift, double height, LimbLeg leg) {
		return jointStep(pattern, duty, cycleTicks, stride, lift, height, leg, 0.0, 0.0);
	}

	/** R3: as above, the foot {@code out} from under the hip, the walk's posture {@code upright} (LimbGaitParams). */
	public static double jointStep(int pattern, double duty, double cycleTicks, double stride, double lift, double height, LimbLeg leg, double out,
			double upright) {
		return jointStep(pattern, duty, cycleTicks, stride, lift, height, leg, out, upright, 1, 0.0);
	}

	/** An oblique mount also has to sweep the hip yaw over each straight stride. */
	static double jointStep(int pattern, double duty, double cycleTicks, double stride, double lift, double height, LimbLeg leg, double out,
			double upright, int dir, double mountTurn) {
		LimbGaitParams g = new LimbGaitParams();
		g.pattern = pattern;
		g.duty = duty;
		g.cycleTicks = cycleTicks;
		g.rampTicks = cycleTicks;
		g.dir = dir;
		g.setMountTurn(mountTurn);
		g.stride = stride;
		g.lift = lift;
		g.height = height;
		g.out = out;
		g.upright = upright;
		g.uprightStand = upright;
		double worst = 0.0;
		double[] prev = null;
		int n = (int) Math.ceil(cycleTicks * 4) + 4;
		for (int i = 0; i <= n; i++) {
			double t = i * 0.25;
			double[] a = targets(g, t + 4.0 * cycleTicks, -1, leg, leg.joints());
			if (prev != null) {
				if (mountTurn != 0.0) worst = Math.max(worst, Math.abs(a[1] - prev[1]) * 4.0);
				for (int r = 0; r < a.length; r += 2) {
					worst = Math.max(worst, Math.abs(a[r] - prev[r]) * 4.0);
				}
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
