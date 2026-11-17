package com.yourname.radaraddon.limb;

/**
 * LIMB-3: one walk (or stand) for every leg of a walker, worked out once so all of them share it (a leg alone has no gait).
 * Input per leg: its facing, its rest hip pivot and its {@link LimbLeg#length} (all in one rigid frame: the ship's
 * shipyard, block coordinates). Output per leg: phase, direction (+1 facing the walking direction, −1 facing back),
 * stand height; shared: stride, lift, cycle, duty.
 * <ul>
 *   <li>Roles: front / right from the hip relative to the hips' centroid along the walking direction and its right.</li>
 *   <li>Sizes from the shortest leg: lift {@link LimbGait#LIFT} of it (R1: up to {@link LimbGait#LIFT_FAST} more as the trot
 *       turns fast). Every foot stands on one ground plane g (body
 *       frame): each leg reaches {@link LimbGait#HEIGHT} of its own length below its hip at most, g = the highest of
 *       those, height<sub>i</sub> = hip<sub>i</sub> − g.</li>
 *   <li>Stride and cycle from the speed (R1, user 11-17 「能否让他跑的更快」): slow - stride {@link LimbGait#STRIDE} of the
 *       shortest leg, the cycle as long as the speed needs; faster - the cycle stays at {@link LimbGait#MIN_CYCLE} and the
 *       stride grows up to {@link LimbGait#STRIDE_MAX}; faster still - the cycle shortens until a joint target would move
 *       more than {@link LimbGait#JOINT_TICK_MAX} in a tick on some leg ({@link LimbGait#jointStep}: the servo could not
 *       follow and the feet would land late). The trot's duty drops with speed ({@link LimbGait#duty(int, double, double)}).
 *       LIMB-3 capped the cycle at 1.6 s with the short stride: 1.15 m/s.</li>
 *   <li>Walking needs every leg facing the walking direction or straight back (the legs swing in their own plane), no hip
 *       within {@link #MIDDLE} of the centre lines (front or back, left or right must be clear) and a leg in each of the
 *       four corners. Standing needs none of that. (R3d, superseded: four or more legs anywhere - the gait comes from
 *       where the feet stand around the centre of mass, LimbSupport; MIDDLE_LEG / CORNERS no longer come back.)</li>
 *   <li>Speed (m/s): clamped to [{@link #SPEED_MIN}, what the joints allow]; {@link #speed} is what the walk will do.</li>
 * </ul>
 * Pure (no game classes). Top-level class.
 */
public final class LimbWalkPlan {
	public static final int OK = 0, NO_LEGS = 1, SIDEWAYS = 2, MIDDLE_LEG = 3, CORNERS = 4;
	/**
	 * R3d (user 11-17 「做双足和4足6足8足和更多足的 … 玩家无论怎么搭建 系统自动自适应控制」): fewer than four legs (two and three
	 * stand only on a moving balance - not yet); no order of lifting one leg at a time keeps the centre of mass over the feet.
	 */
	public static final int FEW_LEGS = 5, UNSTABLE = 6;
	/**
	 * R3d: a split into two groups taking turns walks (a generalised trot) when, the feet where they stand, each group's
	 * support reaches within this far (blocks) of the centre of mass (a quadruped's diagonal pair: on its line, 0; a
	 * hexapod's tripod: inside it); else the walk lifts one leg at a time (LimbSupport#wave).
	 */
	public static final double LINE_TOL = 0.25;
	/**
	 * R3d: a crawl walks while the centre of mass stays within this share of the shortest leg outside the feet down (the
	 * swing is short, the body tips toward the lifted leg only while it is up). Offline, 6-block legs: a quadruped with its
	 * tail leg on the centre line, −1.70 at worst, walked tilting 7.3°; the legs on its front half (−0.95) 3.0°.
	 */
	public static final double WAVE_MIN = -0.35;
	/**
	 * R3d: no walk unless, all feet down where they stand, the centre of mass is this far (blocks) inside them (an UNSTABLE
	 * plan carries that margin in {@link #support}; the stand command warns below it).
	 */
	public static final double STAND_MIN = 0.5;
	public static final double MIDDLE = 0.5, SPEED_MIN = 0.05;
	/**
	 * R3 (user 11-17 「前肢总是好像跪在台阶或者地上」): three-link legs stand and walk with their foot links this upright
	 * (LimbLeg#joints) up to UPRIGHT_SLOW m/s, go over to knee and ankle bent alike by UPRIGHT_FAST (offline 2/2/2: more
	 * upright the joints turn faster - 0.8: 240 deg/s walking, 870 over an obstacle; bent alike they fold furthest for the
	 * least travel - 5 m/s at 400 deg/s).
	 */
	public static final double UPRIGHT = 0.45, UPRIGHT_SLOW = 1.5, UPRIGHT_FAST = 3.0;
	/**
	 * R3: a walk's cycle is at most this long (s); slower walks take shorter steps. Offline (three-link legs, R2 too) a
	 * 0.1 m/s crawl's cycle was 15 s: what the heading hold turned grew each stance's stride to its cap, the hips' yaw to
	 * its limit, and the walker rolled over (0.05 m/s: 34-43° tilt; a 0.1-0.2 m/s trot 27-48°). Shorter cycles also
	 * turn a slow walk faster (the legs' stride capacity per second limits the turn rate: offline 0.5 m/s, 15 deg/s
	 * asked, 100° in 25 s at 3.0, 116° at 2.4). Kept at or above 2.31 s, the cycle of R1's 0.8 m/s acceptance walk.
	 */
	public static final double MAX_CYCLE = 2.4;

	public final int error;
	/** The leg in error (index), −1 none. */
	public final int errorLeg;
	public final double stride, lift, cycleTicks, speed;
	/** Share of the cycle a foot is down (R1: the trot's by speed). */
	public final double duty;
	public final double[] phase, height;
	public final int[] dir;
	/** R2: ticks the walk takes to start / stop ({@link LimbGait#rampTicks}). */
	public final double rampTicks;
	/** R2: each hip from the hips' centroid along the walking direction and to its right (turning, LimbAdapt#steer). */
	public final double[] along, side;
	/** R2: the longest stride a leg may take (turning: the outer legs). */
	public final double strideMax;
	/** R3: each foot out from under its hip along its facing (LimbLeg#standOut), the walk's foot-link posture (1 upright). */
	public final double[] out;
	public final double upright;
	/**
	 * R3d: the walk's support margin (LimbSupport#gaitMargin, blocks: the centre of mass inside the feet down; a trot's
	 * pairs: about 0); whether the legs take turns in two groups (a trot or its kind), how many lift with the first; the
	 * walk asked as a trot that lifts one leg at a time instead (no split held the body).
	 */
	public double support = Double.NaN;
	public boolean alternating;
	public int groupSize;
	public boolean fellBack;
	private final int pattern;

	private LimbWalkPlan(int error, int errorLeg, int pattern, double stride, double lift, double cycleTicks, double speed, double duty,
			double[] phase, double[] height, int[] dir, double[] along, double[] side, double strideMax, double[] out, double upright, double leg) {
		this.pattern = pattern;
		this.out = out;
		this.upright = upright;
		this.strideMax = strideMax;
		this.duty = duty;
		this.rampTicks = LimbGait.rampTicks(cycleTicks, speed, leg);
		this.along = along;
		this.side = side;
		this.error = error;
		this.errorLeg = errorLeg;
		this.stride = stride;
		this.lift = lift;
		this.cycleTicks = cycleTicks;
		this.speed = speed;
		this.phase = phase;
		this.height = height;
		this.dir = dir;
	}

	public boolean ok() {
		return error == OK;
	}

	/**
	 * A plan: {@code pattern} STAND (walkFacing ignored), TROT or CRAWL at {@code speed} m/s toward {@code walkFacing2d};
	 * per leg {@code facing2d[i]}, {@code hips[i]} {x, y, z}, {@code lengths[i]}.
	 */
	public static LimbWalkPlan of(int pattern, double speed, int walkFacing2d, int[] facing2d, double[][] hips, double[] lengths) {
		LimbLeg[] legs = new LimbLeg[lengths.length];
		for (int i = 0; i < legs.length; i++) {
			legs[i] = new LimbLeg(lengths[i] / 2, lengths[i] / 2, 0.0, 0.0, new double[3], new double[3]);
		}
		return of(pattern, speed, walkFacing2d, facing2d, hips, legs);
	}

	/** As {@link #of(int, double, int, int[], double[][], double[])} with each leg's own geometry (its joints' speed). */
	public static LimbWalkPlan of(int pattern, double speed, int walkFacing2d, int[] facing2d, double[][] hips, LimbLeg[] legs) {
		return of(pattern, speed, walkFacing2d, facing2d, hips, legs, null);
	}

	/**
	 * R3d: as above with the body's centre of mass {@code com} {x, z} (same frame as the hips; null = the hips' centroid):
	 * the gait's support is reckoned around it (a player's walker need not carry its mass in the middle of its legs -
	 * offline a quadruped with one hind leg on the centre line, its mass 0.75 off the hips' centroid, trotted on a pair
	 * whose line missed the mass by a block and rolled over).
	 */
	public static LimbWalkPlan of(int pattern, double speed, int walkFacing2d, int[] facing2d, double[][] hips, LimbLeg[] legs, double[] com) {
		int n = facing2d.length;
		if (n == 0 || hips.length != n || legs.length != n) {
			return fail(NO_LEGS, -1);
		}
		double[] lengths = new double[n];
		for (int i = 0; i < n; i++) {
			lengths[i] = legs[i].size();   // R3e: an arched leg walks as big as it stands high
		}
		double shortest = Double.POSITIVE_INFINITY, ground = Double.NEGATIVE_INFINITY, cx = 0, cz = 0;
		for (int i = 0; i < n; i++) {
			shortest = Math.min(shortest, lengths[i]);
			ground = Math.max(ground, hips[i][1] - legs[i].standHeight());   // R3e: an arched leg its own height
			cx += hips[i][0] / n;
			cz += hips[i][2] / n;
		}
		double[] height = new double[n], phase = new double[n];
		int[] dir = new int[n];
		for (int i = 0; i < n; i++) {
			height[i] = hips[i][1] - ground;
			dir[i] = 1;
		}
		double stride = LimbGait.STRIDE * shortest, lift = LimbGait.LIFT * shortest;
		double[] out = new double[n];
		for (int i = 0; i < n; i++) {
			out[i] = legs[i].standOut(height[i]);
		}
		boolean walking = pattern == LimbGait.TROT || pattern == LimbGait.CRAWL;
		double[] alongs = new double[n], sides = new double[n];
		if (!walking) {
			return new LimbWalkPlan(OK, -1, pattern, stride, lift, Double.POSITIVE_INFINITY, 0.0, LimbGait.duty(pattern), phase, height, dir,
					alongs, sides, LimbGait.STRIDE_MAX * shortest, out, UPRIGHT, shortest);
		}
		double[] f = LimbKinematics.forward(walkFacing2d), r = LimbKinematics.right(walkFacing2d);
		int corners = 0;
		boolean middle = false;
		for (int i = 0; i < n; i++) {
			int d = Math.floorMod(facing2d[i] - walkFacing2d, 4);
			if (d == 1 || d == 3) {
				return fail(SIDEWAYS, i);
			}
			dir[i] = d == 0 ? 1 : -1;
			double along = (hips[i][0] - cx) * f[0] + (hips[i][2] - cz) * f[2];
			double side = (hips[i][0] - cx) * r[0] + (hips[i][2] - cz) * r[2];
			middle |= Math.abs(along) < MIDDLE || Math.abs(side) < MIDDLE;
			alongs[i] = along;
			sides[i] = side;
			boolean front = along > 0, right = side > 0;
			corners |= 1 << ((front ? 2 : 0) + (right ? 1 : 0));
			phase[i] = LimbGait.phase(pattern, front, right);
		}
		if (n < 4) {
			return fail(FEW_LEGS, -1);
		}
		// R3d: four legs at the four corners walk as ever (trot: diagonal pairs; crawl: the lateral sequence); any other
		// layout gets its phases from where its feet stand (LimbSupport), after the stride is known
		boolean classic = n == 4 && corners == 15 && !middle;
		double v = Math.max(SPEED_MIN, Double.isFinite(speed) ? speed : SPEED_MIN);
		if (pattern == LimbGait.TROT) {
			v = Math.min(v, LimbGait.Q_SPRINT * shortest);   // R3b: the sprint's top (24 m/s on 6-block legs; real client to 23)
		}
		// R3d: where the feet stand (walk frame, the centre of mass at the origin): the gait's support
		double ca = 0.0, cs = 0.0;
		if (com != null && com.length >= 2 && Double.isFinite(com[0]) && Double.isFinite(com[1])) {
			ca = (com[0] - cx) * f[0] + (com[1] - cz) * f[2];
			cs = (com[0] - cx) * r[0] + (com[1] - cz) * r[2];
		}
		double[] fx = new double[n], fy = new double[n];
		boolean[] all = new boolean[n];
		for (int i = 0; i < n; i++) {
			fx[i] = alongs[i] + dir[i] * out[i] - ca;
			fy[i] = sides[i] - cs;
			all[i] = true;
		}
		double still = LimbSupport.margin(fx, fy, all, 0.0, 0.0);
		if (still < STAND_MIN) {
			LimbWalkPlan tip = fail(UNSTABLE, -1);   // the mass (nearly) outside every foot down: no gait lifts a leg and keeps it up
			tip.support = still;
			return tip;
		}
		// a crawl on any layout but the four corners lifts mirror pairs together if it can (LimbSupport#together)
		int together = pattern == LimbGait.CRAWL && !classic ? LimbSupport.together(fx, fy) : 1;
		double duty = pattern == LimbGait.CRAWL ? LimbGait.waveDuty(n, together) : LimbGait.duty(pattern, v, shortest), comfort = LimbGait.MIN_CYCLE * 20.0;
		// R3b: past the run a trot sprints - longer strides, faster joints (LimbGait#sprint); up to the run nothing changes
		double strideMax = (pattern == LimbGait.TROT ? LimbGait.strideMax(v, shortest) : LimbGait.STRIDE_MAX) * shortest;
		double tickMax = pattern == LimbGait.TROT ? LimbGait.jointTickMax(v, shortest) : LimbGait.JOINT_TICK_MAX;
		double fast = pattern == LimbGait.TROT ? (LimbGait.duty(pattern) - duty) / (LimbGait.duty(pattern) - LimbGait.DUTY_FAST) : 0.0;
		lift *= 1.0 + LimbGait.LIFT_FAST * Math.max(0.0, Math.min(1.0, fast));
		double cycle = stride / (duty * v) * 20.0;
		if (cycle > MAX_CYCLE * 20.0) {
			// R3: slow - short steps, not slow long ones (a turn or the heading hold grows a stride over its stance)
			cycle = MAX_CYCLE * 20.0;
			stride = v * duty * MAX_CYCLE;
		}
		if (cycle < comfort) {
			stride = Math.min(strideMax, v * duty * comfort / 20.0);
			cycle = stride / (duty * v) * 20.0;
		}
		double upright = upright(v);
		cycle = Math.max(cycle, leastCycle(pattern, duty, cycle, stride, lift, height, legs, out, upright, tickMax));
		boolean alternating = pattern == LimbGait.TROT;
		if (classic && pattern == LimbGait.TROT && LimbSupport.gaitMargin(fx, fy, phase, LimbGait.DUTY_FAST, 0.0) < -LINE_TOL) {
			classic = false;   // R3d: four corners, but the mass off the diagonals' crossing - search as any layout
		}
		if (classic && pattern == LimbGait.CRAWL && LimbSupport.gaitMargin(fx, fy, phase, duty, stride) < -LINE_TOL) {
			classic = false;   // R3d: four corners, but the lateral sequence lets the mass out of the feet down
		}
		if (!classic) {
			double[] split = pattern == LimbGait.TROT ? LimbSupport.alternate(fx, fy, LimbGait.DUTY_FAST, 0.0) : null;
			if (split != null && split[n] >= -LINE_TOL) {
				System.arraycopy(split, 0, phase, 0, n);
			} else {
				if (pattern == LimbGait.TROT) {
					// no two groups hold the body up in turn: one leg at a time
					LimbWalkPlan crawl = of(LimbGait.CRAWL, speed, walkFacing2d, facing2d, hips, legs, com);
					crawl.fellBack = crawl.ok();
					return crawl;
				}
				double[] w = LimbSupport.wave(fx, fy, duty, stride, together);
				if (w == null || w[n] < WAVE_MIN * shortest) {
					return fail(UNSTABLE, -1);
				}
				System.arraycopy(w, 0, phase, 0, n);
				alternating = false;
			}
		} else {
			alternating = pattern == LimbGait.TROT;
		}
		LimbWalkPlan plan = new LimbWalkPlan(OK, -1, pattern, stride, lift, cycle, stride / (duty * cycle / 20.0), duty, phase, height, dir, alongs,
				sides, strideMax, out, upright, shortest);
		plan.support = LimbSupport.gaitMargin(fx, fy, phase, duty, stride);
		plan.alternating = alternating;
		int first = 0;
		for (int i = 0; i < n; i++) {
			first += alternating && phase[i] == phase[0] ? 1 : 0;
		}
		plan.groupSize = alternating ? first : together;
		return plan;
	}

	/** R3: the foot-link posture of a walk at {@code v} m/s (UPRIGHT up to UPRIGHT_SLOW, 0 from UPRIGHT_FAST). */
	public static double upright(double v) {
		return UPRIGHT * Math.max(0.0, Math.min(1.0, (UPRIGHT_FAST - v) / (UPRIGHT_FAST - UPRIGHT_SLOW)));
	}

	/** R2: leg {@code i}'s gait from this plan (straight, no turn, flat ground). */
	public LimbGaitParams params(int i) {
		LimbGaitParams g = new LimbGaitParams();
		g.pattern = pattern;
		g.duty = duty;
		g.cycleTicks = cycleTicks;
		g.rampTicks = rampTicks;
		g.phase = i < phase.length ? phase[i] : 0.0;
		g.dir = i < dir.length ? dir[i] : 1;
		g.stride = stride;
		g.lift = lift;
		g.height = i < height.length ? height[i] : 0.0;
		g.speed = speed;
		g.along = i < along.length ? along[i] : 0.0;
		g.side = i < side.length ? side[i] : 0.0;
		g.out = i < out.length ? out[i] : 0.0;
		g.upright = upright;
		g.uprightStand = UPRIGHT;
		for (int k = 0; k < along.length; k++) {
			// the farthest foot (R3: out from under its hip)
			g.reachAlong = Math.max(g.reachAlong, Math.abs(along[k] + (k < dir.length ? dir[k] : 1) * (k < out.length ? out[k] : 0.0)));
			g.reachSide = Math.max(g.reachSide, Math.abs(side[k]));
		}
		g.strideMax = strideMax;
		return g;
	}

	/**
	 * R3c: a stand's gait {@code stand} in the frame of a walk plan's {@code frame} (the same leg's): its direction and its
	 * hip's place along / across the walk, the farthest feet - the body's nose is that walk's forward (a pitch, the legs'
	 * ground plane, the levelling against the hips' centroid). Returns {@code stand}.
	 */
	public static LimbGaitParams framed(LimbGaitParams stand, LimbGaitParams frame) {
		stand.dir = frame.dir;
		stand.along = frame.along;
		stand.side = frame.side;
		stand.reachAlong = frame.reachAlong;
		stand.reachSide = frame.reachSide;
		return stand;
	}

	/**
	 * Shortest cycle (ticks, from {@code from} up, half-tick steps) every leg's joints can follow at this stride: no joint
	 * target moves more than {@link LimbGait#JOINT_TICK_MAX} in a tick.
	 */
	static double leastCycle(int pattern, double duty, double from, double stride, double lift, double[] height, LimbLeg[] legs, double[] out,
			double upright) {
		return leastCycle(pattern, duty, from, stride, lift, height, legs, out, upright, LimbGait.JOINT_TICK_MAX);
	}

	/** R3b: as above, no joint target moving more than {@code tickMax} degrees in a tick (a sprint plans faster joints). */
	static double leastCycle(int pattern, double duty, double from, double stride, double lift, double[] height, LimbLeg[] legs, double[] out,
			double upright, double tickMax) {
		double t = Math.max(6.0, from);
		for (; t < 400.0; t += 0.5) {
			boolean ok = true;
			for (int i = 0; i < legs.length && ok; i++) {
				ok = LimbGait.jointStep(pattern, duty, t, stride, lift, height[i], legs[i], out[i], upright) <= tickMax;
			}
			if (ok) {
				return t;
			}
		}
		return t;
	}

	private static LimbWalkPlan fail(int error, int leg) {
		return new LimbWalkPlan(error, leg, LimbGait.OFF, 0, 0, Double.POSITIVE_INFINITY, 0, 0, new double[0], new double[0], new int[0],
				new double[0], new double[0], 0.0, new double[0], UPRIGHT, 0.0);
	}
}
