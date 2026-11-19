package com.yourname.radaraddon.crane.rig;

import com.yourname.radaraddon.crane.CraneHoistMath;
import com.yourname.radaraddon.crane.TelescopicBoomMath;

/**
 * RIG-2 (PL-013 flat crane): the joint servos of one crane, in part-table order. Pure (no game classes), the same code on
 * both sides (TK-005): the server is the authority; the client steps toward the synced targets with the same
 * {@link #step}, never with Create's speed scale, and compares with the server only when a packet arrives
 * ({@link #resync}): past {@link #threshold} it takes the server's value, otherwise it keeps its own. Units: root and luff in degrees (luff up positive), slide and hoist in blocks; speeds per second.
 * <p>
 * An unlimited root (no limits, the default) keeps its value in [-180, 180): leaving it shifts value, previous value and
 * target together by whole turns (both sides, same rule). Top-level class.
 */
public final class CraneRigServo {

	/**
	 * Client re-snap thresholds, at least (TK-005: 12 degrees for a turn; TelescopicBoomMath.RESNAP blocks for a linear
	 * joint), and what the joint covers in {@link #RESNAP_SECONDS} at its speed (RIG-2 review 4: a fast joint must not jump
	 * back at every packet).
	 */
	public static final double ANGLE_RESNAP = 12.0, LINEAR_RESNAP = TelescopicBoomMath.RESNAP, RESNAP_SECONDS = 0.3;
	/** Defaults (old turret / luff / boom / hoist, OrdinanceTelBlockEntity, OrdinanceTelNestControl, CraneHoistMath). */
	public static final double ROOT_SPEED = 45.0, LUFF_SPEED = 15.0;
	public static final double LUFF_UP = 80.0, LUFF_DOWN = 10.0, LUFF_HARD = 80.0;
	/** RIG-8: the floor lowered to 0.5 deg/s so a geared-down turn keeps its rate at 1 RPM (0.75 deg/s). */
	public static final double ANGLE_SPEED_MIN = 0.5, ANGLE_SPEED_MAX = 180.0;
	/**
	 * Slowest linear joint (blocks/s): a piston at 1 RPM (RIG-3: speed follows the shaft down to 1 RPM; the old boom's
	 * TelescopicBoomMath.MIN_SLEW of 0.25 stays for the old boom).
	 */
	public static final double LINEAR_SPEED_MIN = 20.0 / 512.0;
	/** GAN-1 (user 11-05: "小车 4 格/秒"): fastest trolley, blocks/s. */
	public static final double TROLLEY_MAX = 4.0;
	/** GAN-2 (user 11-05: "大车 2 格/秒"): fastest gantry travel, blocks/s. */
	public static final double TRAVEL_MAX = 2.0;

	private final int[] kind;
	private final int[] reach;
	/** GAN-1: a trolley's travel back (its limits are [-back, reach]); 0 for every other kind. */
	private final int[] back;
	private final double[] value, prev, target, speed, min, max;
	/**
	 * RIG-4 stall: the joint may not go past {@code stallAt} in direction {@code stallDir} (NaN: not stalled). Lives in
	 * the servo, not in the target, so the idempotent drive (CraneRigDrive.apply) never re-commands it into a lurch.
	 */
	private final double[] stallAt;
	private final int[] stallDir;
	/**
	 * RIG-S2 (client prediction only, {@link CraneRigFollow}): a joint may not get farther than {@code capTicks} of its
	 * travel from {@code capBase} (NaN: no cap; the server never sets one).
	 */
	private final double[] capBase;
	private int capTicks;
	/**
	 * RIG-S2 (the client's shown servo, {@link CraneRigFollow}): re-snap only past this many ticks of a joint's travel
	 * more than its threshold - a follower is legitimately up to a packet interval behind (catching up) or ahead (held
	 * while a lagging server catches up); 0 on the server and in a prediction.
	 */
	private int followTicks;
	/**
	 * LIMB-3 R2: this servo's own cap on angular speed (deg/s). Cranes keep {@link #ANGLE_SPEED_MAX}; a limb's joints
	 * raise it ({@code LimbJoints.fresh}) for a fast walk. Copied with the servo; set before {@link #load}.
	 */
	private double angleSpeedMax = ANGLE_SPEED_MAX;

	/** Fresh servos at rest (value 0, target 0, default speed and limits); {@code reach} = a slide's sections. */
	public CraneRigServo(int[] kinds, int[] reach) {
		this(kinds, reach, new int[0]);
	}

	/** GAN-1: also {@code back} = a trolley's travel back (a trolley's reach is its travel ahead, at least 0). */
	public CraneRigServo(int[] kinds, int[] reach, int[] back) {
		int n = kinds.length;
		this.kind = kinds.clone();
		this.reach = new int[n];
		this.back = new int[n];
		value = new double[n];
		prev = new double[n];
		target = new double[n];
		speed = new double[n];
		min = new double[n];
		max = new double[n];
		stallAt = new double[n];
		stallDir = new int[n];
		capBase = new double[n];
		java.util.Arrays.fill(stallAt, Double.NaN);
		java.util.Arrays.fill(capBase, Double.NaN);
		for (int i = 0; i < n; i++) {
			this.reach[i] = kinds[i] == CraneRigLayout.TROLLEY ? (i < reach.length ? Math.max(0, reach[i]) : 0)
					: i < reach.length ? Math.max(1, reach[i]) : 1;
			this.back[i] = kinds[i] == CraneRigLayout.TROLLEY && i < back.length ? Math.max(0, back[i]) : 0;
			speed[i] = defaultSpeed(i);
			double[] lim = defaultLimits(i);
			min[i] = lim[0];
			max[i] = lim[1];
		}
	}

	/** RIG-S2: an independent copy (values, targets, speeds, limits, stall; no cap). */
	public CraneRigServo copy() {
		CraneRigServo c = new CraneRigServo(kind, reach, back);
		for (int i = 0; i < kind.length; i++) {
			c.value[i] = value[i];
			c.prev[i] = prev[i];
			c.target[i] = target[i];
			c.speed[i] = speed[i];
			c.min[i] = min[i];
			c.max[i] = max[i];
			c.stallAt[i] = stallAt[i];
			c.stallDir[i] = stallDir[i];
		}
		c.angleSpeedMax = angleSpeedMax;
		return c;
	}

	/** LIMB-3 R2: this servo's angular speed cap (deg/s, at least {@link #ANGLE_SPEED_MIN}); speeds above it come down. */
	public void setAngleSpeedMax(double max) {
		angleSpeedMax = Double.isFinite(max) ? Math.max(ANGLE_SPEED_MIN, max) : ANGLE_SPEED_MAX;
		for (int i = 0; i < kind.length; i++) {
			speed[i] = clampSpeed(i, speed[i]);
		}
	}

	public double angleSpeedMax() {
		return angleSpeedMax;
	}

	public int size() {
		return kind.length;
	}

	public int kind(int i) {
		return kind[i];
	}

	public static boolean angular(int kind) {
		return kind == CraneRigLayout.ROOT || kind == CraneRigLayout.LUFF;
	}

	/** An unlimited (wrapping) root. */
	public boolean wraps(int i) {
		return kind[i] == CraneRigLayout.ROOT && Double.isInfinite(min[i]) && Double.isInfinite(max[i]);
	}

	// ---- step ------------------------------------------------------------------------------------------------------------

	/** One tick (1/20 s) of every joint toward its target, inside its limits; never past it, exactly onto it. */
	public void step() {
		step(1.0);
	}

	/**
	 * RIG-S2 (client prediction, {@link CraneRigFollow}): {@code scale} of a tick - the server's pace, server ticks per
	 * client tick - and not past the cap ({@link #capFromHere}). {@code step(1.0)} is {@link #step()}.
	 */
	public void step(double scale) {
		for (int i = 0; i < kind.length; i++) {
			prev[i] = value[i];
			double next = scale == 1.0 ? peek(i) : peek(i, scale);
			if (!Double.isNaN(capBase[i])) {
				double span = capTicks * speed[i] / 20.0;
				next = clamp(next, capBase[i] - span, capBase[i] + span);
			}
			value[i] = next;
			if (wraps(i)) {
				rewrap(i);
			}
		}
	}

	private double peek(int i, double scale) {
		double to = dest(i), step = speed[i] / 20.0 * scale, gap = to - value[i];
		return Math.abs(gap) <= step ? to : value[i] + Math.copySign(step, gap);
	}

	/**
	 * RIG-S2: from here on, no joint gets farther than {@code ticks} of its travel from where it is now (the server cannot
	 * be farther from the value it last sent by the time it sends again).
	 */
	public void capFromHere(int ticks) {
		capTicks = Math.max(0, ticks);
		System.arraycopy(value, 0, capBase, 0, value.length);
	}

	/**
	 * RIG-S2 (user 11-10, "跟着走"): the client's shown servo follows its prediction of the server ({@code shadow}) one
	 * tick: a joint moves toward the prediction only along its way to its destination, at most {@code catchUp} times its
	 * speed, and holds while the prediction is behind it - it never steps back; off by more than its re-snap threshold
	 * ({@link #threshold}, with the follower's slack) it takes the prediction as it is (lost sync). Never past a stall.
	 */
	public void follow(CraneRigServo shadow, double catchUp) {
		int n = Math.min(kind.length, shadow.kind.length);
		for (int i = 0; i < n; i++) {
			prev[i] = value[i];
			double d = wraps(i) ? CraneRigMath.wrap(shadow.value[i] - value[i]) : shadow.value[i] - value[i];
			if (!Double.isFinite(d)) {
				continue;
			}
			if (Math.abs(d) > threshold(i)) {
				value[i] += d;
				prev[i] = value[i];
			} else {
				double way = dest(i) - value[i];
				if (d * way > 0.0) {
					value[i] += Math.copySign(Math.min(Math.abs(d), catchUp * speed[i] / 20.0), d);
				}
			}
			if (!Double.isNaN(stallAt[i]) && (value[i] - stallAt[i]) * stallDir[i] > 0.0) {
				value[i] = prev[i] = stallAt[i];
			}
			if (wraps(i)) {
				rewrap(i);
			}
		}
	}

	/** RIG-4: the value joint i would have after one step, without stepping (the server probes it first). */
	public double peek(int i) {
		double dest = dest(i), s = speed[i] / 20.0, d = dest - value[i];
		return Math.abs(d) <= s ? dest : value[i] + Math.copySign(s, d);
	}

	/** Where joint i is heading: its target inside its limits, and not past a stall (RIG-4). */
	public double dest(int i) {
		double d = wraps(i) ? target[i] : clamp(target[i], min[i], max[i]);
		if (!Double.isNaN(stallAt[i]) && (d - stallAt[i]) * stallDir[i] > 0.0) {
			d = stallAt[i];
		}
		return d;
	}

	// ---- stall (RIG-4) -------------------------------------------------------------------------------------------------

	/**
	 * Joint i may not go past {@code at} in direction {@code dir} until {@link #clearStall}. The slew never stalls (it is
	 * not probed; RIG-4 review 4): a no-op for ROOT.
	 */
	public void stall(int i, double at, int dir) {
		if (kind[i] == CraneRigLayout.ROOT || !Double.isFinite(at)) {
			return;
		}
		stallAt[i] = at;
		stallDir[i] = dir < 0 ? -1 : 1;
	}

	public void clearStall(int i) {
		stallAt[i] = Double.NaN;
		stallDir[i] = 0;
	}

	public boolean stalled(int i) {
		return !Double.isNaN(stallAt[i]);
	}

	public double stallAt(int i) {
		return stallAt[i];
	}

	public int stallDir(int i) {
		return stallDir[i];
	}

	/** Any joint not yet at its destination. */
	public boolean moving() {
		for (int i = 0; i < kind.length; i++) {
			if (value[i] != dest(i)) {
				return true;
			}
		}
		return false;
	}

	private void rewrap(int i) {
		if (value[i] >= -180.0 && value[i] < 180.0) {
			return;
		}
		double k = 360.0 * Math.floor((value[i] + 180.0) / 360.0);
		value[i] -= k;
		prev[i] -= k;
		target[i] -= k;
		if (!Double.isNaN(stallAt[i])) {
			stallAt[i] -= k;
		}
		if (!Double.isNaN(capBase[i])) {
			capBase[i] -= k;
		}
	}

	// ---- values ----------------------------------------------------------------------------------------------------------

	public double value(int i) {
		return value[i];
	}

	/** Value between the last two ticks (render). */
	public double value(int i, float partialTicks) {
		return prev[i] + (value[i] - prev[i]) * partialTicks;
	}

	public double[] values() {
		return value.clone();
	}

	public double target(int i) {
		return target[i];
	}

	public double speed(int i) {
		return speed[i];
	}

	public double min(int i) {
		return min[i];
	}

	public double max(int i) {
		return max[i];
	}

	// ---- commands (server) -------------------------------------------------------------------------------------------

	/** New target; returns where the joint will actually go (inside its limits). */
	public double setTarget(int i, double t) {
		if (!Double.isFinite(t)) {
			return dest(i);
		}
		if (wraps(i)) {
			// on the value's turn, not folded: 720 from 0 is two whole turns (the wrap shifts both together)
			target[i] = clamp(t, value[i] - 3600.0, value[i] + 3600.0);
		} else {
			target[i] = clamp(t, min[i], max[i]);
		}
		return dest(i);
	}

	public double setSpeed(int i, double s) {
		speed[i] = clampSpeed(i, s);
		return speed[i];
	}

	/** New limits inside the joint's hard range (ordered); a root given two infinities is unlimited again. */
	public void setLimits(int i, double lo, double hi) {
		double[] h = hardLimits(i);
		boolean free = kind[i] == CraneRigLayout.ROOT && Double.isInfinite(lo) && Double.isInfinite(hi);
		if (free) {
			min[i] = Double.NEGATIVE_INFINITY;
			max[i] = Double.POSITIVE_INFINITY;
			rewrap(i);
			return;
		}
		double a = clamp(Double.isFinite(lo) ? lo : h[0], h[0], h[1]);
		double b = clamp(Double.isFinite(hi) ? hi : h[1], h[0], h[1]);
		min[i] = Math.min(a, b);
		max[i] = Math.max(a, b);
		target[i] = clamp(target[i], min[i], max[i]);
	}

	/** Disassembly / reset: every joint at {@code v} (clamped), not moving. */
	/**
	 * LIMB-14 (additive): joint {@code i} back to {@code v} this tick - value and target, inside its limits - keeping the
	 * previous tick's value (drawn moving from there, not jumping), unlike {@link #snapTo}.
	 */
	public void revert(int i, double v) {
		double x = wraps(i) ? v : clamp(v, min[i], max[i]);
		value[i] = target[i] = x;
		if (wraps(i)) {
			rewrap(i);
		}
	}

	public void snapTo(int i, double v) {
		clearStall(i);
		double x = wraps(i) ? v : clamp(v, min[i], max[i]);
		value[i] = prev[i] = target[i] = x;
		if (wraps(i)) {
			rewrap(i);
		}
	}

	// ---- client sync ---------------------------------------------------------------------------------------------------

	/**
	 * Client, a packet from the server: targets, speeds and limits are the server's; a value is taken from the server only
	 * on {@code first} or when it is off by more than the threshold, otherwise the client keeps its own (a wrapping root
	 * re-expressed on the server's turn). Returns the joints taken from the server (bit i; RIG-P probe).
	 */
	public int resync(CraneRigServo server, boolean first) {
		int n = Math.min(kind.length, server.kind.length), mask = 0;
		for (int i = 0; i < n; i++) {
			min[i] = server.min[i];
			max[i] = server.max[i];
			speed[i] = server.speed[i];
			target[i] = server.target[i];
			stallAt[i] = server.stallAt[i];
			stallDir[i] = server.stallDir[i];
			double sv = server.value[i];
			boolean wrap = wraps(i);
			double diff = wrap ? CraneRigMath.wrap(value[i] - sv) : value[i] - sv;
			if (first || !Double.isFinite(diff) || Math.abs(diff) > threshold(i)) {
				value[i] = prev[i] = sv;
				mask |= 1 << i;
			} else if (wrap) {
				double shift = sv + diff - value[i];
				value[i] += shift;
				prev[i] += shift;
			}
			if (!Double.isNaN(stallAt[i]) && (value[i] - stallAt[i]) * stallDir[i] > 0.0) {
				// past the server's stall already: put it there at once, not walked back at its speed (RIG-4 review 7)
				value[i] = prev[i] = stallAt[i];
			}
		}
		return mask;
	}

	/**
	 * Re-snap threshold of joint i at its (synced) speed: max(floor, speed × RESNAP_SECONDS); a follower (RIG-S2) adds
	 * {@code followTicks} of its travel.
	 */
	public double threshold(int i) {
		return resnap(i) + followTicks * speed[i] / 20.0;
	}

	private double resnap(int i) {
		return Math.max(angular(kind[i]) ? ANGLE_RESNAP : LINEAR_RESNAP, speed[i] * RESNAP_SECONDS);
	}

	/** RIG-S2: this servo is a client's shown servo following a prediction ({@link #threshold}). */
	public void followSlack(int ticks) {
		followTicks = Math.max(0, ticks);
	}

	// ---- saved / synced state ----------------------------------------------------------------------------------------

	/**
	 * Saved state back in (NaN entries: the default). Values and targets are clamped to the limits, limits to the hard
	 * range, speeds to their range.
	 */
	public void load(int i, double v, double t, double s, double lo, double hi) {
		if (!Double.isNaN(lo) || !Double.isNaN(hi)) {
			setLimits(i, Double.isNaN(lo) ? Double.NEGATIVE_INFINITY : lo, Double.isNaN(hi) ? Double.POSITIVE_INFINITY : hi);
		}
		speed[i] = Double.isNaN(s) ? defaultSpeed(i) : clampSpeed(i, s);
		double x = Double.isFinite(v) ? (wraps(i) ? v : clamp(v, min[i], max[i])) : 0.0;
		value[i] = prev[i] = x;
		target[i] = Double.isFinite(t) ? (wraps(i) ? t : clamp(t, min[i], max[i])) : x;
		if (wraps(i)) {
			rewrap(i);
		}
	}

	/** RIG-4: a saved / synced stall back in (NaN: none). */
	public void loadStall(int i, double at, double dir) {
		if (Double.isNaN(at) || Double.isNaN(dir) || dir == 0.0) {
			clearStall(i);
		} else {
			stall(i, at, dir < 0.0 ? -1 : 1);
		}
	}

	// ---- defaults ----------------------------------------------------------------------------------------------------

	double defaultSpeed(int i) {
		return switch (kind[i]) {
			case CraneRigLayout.ROOT -> ROOT_SPEED;
			case CraneRigLayout.LUFF -> LUFF_SPEED;
			case CraneRigLayout.HOIST -> CraneHoistMath.DEFAULT_SLEW;
			default -> TelescopicBoomMath.DEFAULT_SLEW;
		};
	}

	double[] defaultLimits(int i) {
		return switch (kind[i]) {
			case CraneRigLayout.ROOT -> new double[] {Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY};
			case CraneRigLayout.LUFF -> new double[] {-LUFF_DOWN, LUFF_UP};
			case CraneRigLayout.HOIST -> new double[] {0.0, CraneHoistMath.DEFAULT_MAX};
			case CraneRigLayout.TROLLEY -> new double[] {-back[i], reach[i]};
			default -> new double[] {0.0, reach[i]};
		};
	}

	double[] hardLimits(int i) {
		return switch (kind[i]) {
			case CraneRigLayout.ROOT -> new double[] {-3600.0, 3600.0};
			case CraneRigLayout.LUFF -> new double[] {-LUFF_HARD, LUFF_HARD};
			case CraneRigLayout.HOIST -> new double[] {0.0, CraneHoistMath.REACH};
			case CraneRigLayout.TROLLEY -> new double[] {-back[i], reach[i]};
			default -> new double[] {0.0, reach[i]};
		};
	}

	double clampSpeed(int i, double s) {
		if (!Double.isFinite(s)) {
			return defaultSpeed(i);
		}
		return angular(kind[i]) ? clamp(s, ANGLE_SPEED_MIN, angleSpeedMax)
				: kind[i] == CraneRigLayout.TROLLEY ? clamp(s, LINEAR_SPEED_MIN, TROLLEY_MAX)
				: kind[i] == CraneRigLayout.TRAVEL ? clamp(s, LINEAR_SPEED_MIN, TRAVEL_MAX)
				: clamp(s, LINEAR_SPEED_MIN, TelescopicBoomMath.MAX_SLEW);
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}
}
