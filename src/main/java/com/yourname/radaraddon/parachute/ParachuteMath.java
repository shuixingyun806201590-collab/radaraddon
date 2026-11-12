package com.yourname.radaraddon.parachute;

/**
 * PC-1 / PC-2: the flight of a canopy, one tick (1/20 s) at a time, in blocks a tick and MC degrees - the square ram-air
 * paraglider ({@link #step}, 滑翔伞), the round paratrooper canopy ({@link #stepRound}, 降落伞: user 11-11 "这是滑翔伞")
 * and the cargo canopy of an airdrop ({@link #stepCargo}); the opening is the same for all three ({@link #pull}). Pure
 * (offline tests through javac); the controlling client runs a jumper's (ParachuteEntity), the server a crate's
 * (AirdropCrateEntity) and checks every landing.
 * <ul>
 * <li>Opening ({@link #DEPLOY_TICKS}): free fall (vanilla gravity and drag) blends into the canopy's pull as it
 * leaves the bag and inflates; the faster the jumper falls past the canopy's own speed the harder it brakes
 * ({@link #OPEN_DRAG}), but its pull against free fall is capped ({@link #MAX_PULL}: about 7 g net, never a dead stop in
 * one tick). A short fall is braked within about 10 blocks, one at terminal speed within about 30.</li>
 * <li>Flying: the canopy glides along its heading; forward (W) dives faster, back (S) brakes; strafe turns the
 * heading (A left) and a turn sinks faster; jump flares - near the ground it nearly stops the sink for about a second,
 * held longer the canopy stalls.</li>
 * <li>Landing: a sink faster than {@link #HARD_LANDING} hurts ({@link #landingDamage}).</li>
 * </ul>
 * State: {vx, vy, vz, yaw, yawRate, flare, flareIn}. Top-level class.
 */
public final class ParachuteMath {
	private ParachuteMath() {}

	/** Ticks the canopy takes to open (pilot chute, bag, inflation). */
	public static final int DEPLOY_TICKS = 24;
	/** Vanilla free fall, a tick. */
	public static final double GRAVITY = 0.08, AIR_DRAG = 0.98;
	/** Glide: forward speed and sink, a tick - normal, diving (W), braking (S). */
	public static final double GLIDE = 0.30, SINK = 0.20, DIVE_GLIDE = 0.40, DIVE_SINK = 0.27, BRAKE_GLIDE = 0.14, BRAKE_SINK = 0.15;
	/** Turning: heading rate at full strafe (deg a tick), how fast the rate follows the input, the extra sink at full turn. */
	public static final double TURN_MAX = 4.0, TURN_FOLLOW = 0.25, TURN_SINK = 0.08;
	/** Flare: sink at full flare, flare energy spent / regained a tick, how fast it comes in, the stall sink when spent. */
	public static final double FLARE_SINK = 0.04, FLARE_SPEND = 0.05, FLARE_REGAIN = 0.01, FLARE_IN = 0.25, STALL_SINK = 0.32;
	/**
	 * How fast the speed follows the canopy (a tick), and the largest pull of the canopy against free fall in one tick
	 * (gravity 0.08 included: 0.25 leaves 0.17 a tick, about 7 g, of slowing - the opening shock).
	 */
	public static final double FOLLOW = 0.16, MAX_PULL = 0.25;
	/**
	 * Drag growing with the miss (blocks a tick) between the speed and the canopy's own, past {@link #DRAG_FROM}: a fast
	 * fall into an opening canopy brakes hard, the glide, turns and flare (misses mostly under DRAG_FROM) barely feel it; the
	 * follow never past {@link #FOLLOW_MAX}.
	 */
	public static final double OPEN_DRAG = 0.6, DRAG_FROM = 0.10, FOLLOW_MAX = 0.7;
	/** Ticks of the pull spent on the pilot chute and bag before the canopy starts to bite. */
	public static final int BAG_TICKS = 2;
	/**
	 * Round canopy: it mostly sinks (about 5 blocks a second, a paratrooper's), drifting a little along its heading;
	 * the front risers (W) slip it forward, the rear ones (S) hold it; a pulled side riser (A / D) turns it slowly
	 * and sinks it a little more. No glide, no flare.
	 */
	public static final double ROUND_SINK = 0.25, ROUND_DRIFT = 0.06, ROUND_SLIP = 0.13, ROUND_HOLD = 0.0, ROUND_TURN = 1.6,
			ROUND_TURN_SINK = 0.02;
	/** Cargo canopy: a heavier load under it, sinking straight down; under a cluster of three, a double load a little slower. */
	public static final double CARGO_SINK = 0.30, CLUSTER_SINK = 0.27;
	/** Never slower than this sink while not flaring (no hovering). */
	public static final double MIN_SINK = 0.05;
	/** Touchdown sink above this hurts; damage per block a tick over it. */
	public static final double HARD_LANDING = 0.42, LANDING_DAMAGE = 25.0;

	/** Indices into the state array. */
	public static final int VX = 0, VY = 1, VZ = 2, YAW = 3, YAW_RATE = 4, FLARE = 5, FLARE_IN_NOW = 6, SIZE = 7;

	/** A fresh state: the jumper's speed and heading at the moment the canopy is pulled; full flare energy. */
	public static double[] start(double vx, double vy, double vz, double yaw) {
		double[] s = new double[SIZE];
		s[VX] = vx;
		s[VY] = vy;
		s[VZ] = vz;
		s[YAW] = yaw;
		s[FLARE] = 1.0;
		return s;
	}

	/**
	 * How open the canopy is after {@code ticks} (0..1): nothing while the bag goes up, then quick at first (it bites
	 * as soon as the cells take air) and easing into full: what its pull and its turning follow.
	 */
	public static double open(double ticks) {
		double p = Math.max(0.0, Math.min(1.0, (ticks - BAG_TICKS) / (DEPLOY_TICKS - BAG_TICKS)));
		return 1.0 - (1.0 - p) * (1.0 - p);
	}

	/**
	 * One tick. {@code forward} / {@code strafe}: the rider's input (-1..1, strafe > 0 = left, as MC's leftImpulse);
	 * {@code jump}: flaring; {@code ticks}: ticks since the pull (opening). Returns the state (changed in place).
	 */
	public static double[] step(double[] s, double forward, double strafe, boolean jump, double ticks) {
		double open = open(ticks);
		// heading: the turn rate follows the strafe input; only an open canopy turns
		double rateGoal = -clamp(strafe, -1.0, 1.0) * TURN_MAX * open;
		s[YAW_RATE] += (rateGoal - s[YAW_RATE]) * TURN_FOLLOW;
		s[YAW] = wrap(s[YAW] + s[YAW_RATE]);
		// flare energy and how far it is in
		boolean flaring = jump && open > 0.99;
		s[FLARE_IN_NOW] += ((flaring ? 1.0 : 0.0) - s[FLARE_IN_NOW]) * FLARE_IN;
		if (flaring) {
			s[FLARE] = Math.max(0.0, s[FLARE] - FLARE_SPEND);
		} else {
			s[FLARE] = Math.min(1.0, s[FLARE] + FLARE_REGAIN);
		}
		// the canopy's speed: glide and sink by the input, the turn, the flare
		double f = clamp(forward, -1.0, 1.0);
		double glide = f >= 0 ? lerp(GLIDE, DIVE_GLIDE, f) : lerp(GLIDE, BRAKE_GLIDE, -f);
		double sink = f >= 0 ? lerp(SINK, DIVE_SINK, f) : lerp(SINK, BRAKE_SINK, -f);
		sink += TURN_SINK * Math.min(1.0, Math.abs(s[YAW_RATE]) / TURN_MAX);
		double flare = s[FLARE_IN_NOW];
		if (flaring && s[FLARE] <= 0.0) {
			sink = lerp(sink, STALL_SINK, flare);
			glide *= 1.0 - 0.7 * flare;
		} else {
			double k = flare * Math.min(1.0, s[FLARE] * 4.0);
			sink = lerp(sink, FLARE_SINK, k);
			glide *= 1.0 - 0.6 * k;
		}
		if (flare < 0.05) {
			sink = Math.max(sink, MIN_SINK);
		}
		double yr = Math.toRadians(s[YAW]);
		return pull(s, -Math.sin(yr) * glide, -sink, Math.cos(yr) * glide, open);
	}

	/**
	 * One tick under a round canopy. {@code forward} -1..1 (the front / rear risers), {@code strafe} -1..1 (> 0 = left);
	 * {@code ticks}: since the pull. Returns the state (changed in place).
	 */
	public static double[] stepRound(double[] s, double forward, double strafe, double ticks) {
		double open = open(ticks);
		double rateGoal = -clamp(strafe, -1.0, 1.0) * ROUND_TURN * open;
		s[YAW_RATE] += (rateGoal - s[YAW_RATE]) * TURN_FOLLOW;
		s[YAW] = wrap(s[YAW] + s[YAW_RATE]);
		s[FLARE_IN_NOW] = 0.0;
		double f = clamp(forward, -1.0, 1.0);
		double drift = f >= 0 ? lerp(ROUND_DRIFT, ROUND_SLIP, f) : lerp(ROUND_DRIFT, ROUND_HOLD, -f);
		double sink = ROUND_SINK + ROUND_TURN_SINK * Math.min(1.0, Math.abs(s[YAW_RATE]) / ROUND_TURN);
		double yr = Math.toRadians(s[YAW]);
		return pull(s, -Math.sin(yr) * drift, -sink, Math.cos(yr) * drift, open);
	}

	/** One tick of a cargo canopy ({@code ticks} since the static line pulled it): straight down, no steering. */
	public static double[] stepCargo(double[] s, double ticks) {
		return pull(s, 0.0, -CARGO_SINK, 0.0, open(ticks));
	}

	/** One tick of a cluster of three cargo canopies (a heavy airdrop): straight down at CLUSTER_SINK. */
	public static double[] stepCluster(double[] s, double ticks) {
		return pull(s, 0.0, -CLUSTER_SINK, 0.0, open(ticks));
	}

	/**
	 * Free fall, and the canopy pulling toward its own speed {@code g}, blended by how {@code open} it is: the drag grows
	 * with the miss, the pull against free fall is capped (the opening shock spread out).
	 */
	static double[] pull(double[] s, double gx, double gy, double gz, double open) {
		double fx = s[VX] * AIR_DRAG, fy = (s[VY] - GRAVITY) * AIR_DRAG, fz = s[VZ] * AIR_DRAG;
		double dx = gx - s[VX], dy = gy - s[VY], dz = gz - s[VZ], miss = Math.sqrt(dx * dx + dy * dy + dz * dz);
		double follow = Math.min(FOLLOW_MAX, FOLLOW + OPEN_DRAG * Math.max(0.0, miss - DRAG_FROM));
		double cx = s[VX] + dx * follow, cy = s[VY] + dy * follow, cz = s[VZ] + dz * follow;
		double ex = (cx - fx) * open, ey = (cy - fy) * open, ez = (cz - fz) * open, e = Math.sqrt(ex * ex + ey * ey + ez * ez);
		if (e > MAX_PULL) {
			double k = MAX_PULL / e;
			ex *= k;
			ey *= k;
			ez *= k;
		}
		s[VX] = fx + ex;
		s[VY] = fy + ey;
		s[VZ] = fz + ez;
		return s;
	}

	/** Damage of a touchdown at {@code sink} blocks a tick (>= 0). */
	public static float landingDamage(double sink) {
		return sink <= HARD_LANDING ? 0.0F : (float) ((sink - HARD_LANDING) * LANDING_DAMAGE);
	}

	/**
	 * The canopy's bank (deg, + = toward the jumper's left, ParachuteShape.frame) for a heading rate (deg a tick; a left
	 * turn is negative in MC yaw): it leans into the turn.
	 */
	public static double bank(double yawRate) {
		return clamp(-yawRate * 7.0, -32.0, 32.0);
	}

	public static double wrap(double deg) {
		double d = (deg + 180.0) % 360.0;
		return (d < 0 ? d + 360.0 : d) - 180.0;
	}

	static double lerp(double a, double b, double t) {
		return a + (b - a) * t;
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}
}
