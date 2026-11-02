package com.yourname.radaraddon;

/**
 * RLV-5 (pure, javac-testable): where a cold-ejected rack AAM is DRAWN in its first ticks.
 *
 * <p>User 11-02: "目前主要是视觉效果的问题". The aircraft is drawn by VS with its own client interpolation, the round by the
 * entity pipeline (position packets + arrow prediction). The two clocks differ by a tick or so, i.e. 3 blocks at
 * 60 m/s, so a round that physically hangs under its pylon is drawn ahead of / beside it. That is a draw-time mismatch,
 * not a physics one; no server number fixes it.
 *
 * <p>So the client draws the round in the aircraft's DRAWN frame: seat + drop (yard -Y) mapped with the ship's render
 * transform, nose along the drawn rack axis, sinking slightly. Over the last {@link #BLEND_TICKS} ticks before the motor
 * lights it hands over to the real entity, so the exhaust (spawned at the entity) starts on the round. Server state is
 * untouched.
 */
public final class RackReleaseVisual {
	/** Hand-over to the real entity over this many ticks, ending at ignition. */
	public static final double BLEND_TICKS = 6.0;
	/** Same as ColdEject.EJECT_BPT / arrow gravity: the drop as drawn in the aircraft's frame. */
	public static final double EJECT_BPT = ColdEject.EJECT_BPT;
	public static final double GRAVITY = 0.05;
	/** Nose sinks this many degrees a tick while unpowered, up to SINK_MAX_DEG. */
	public static final double SINK_DEG = 0.5;
	public static final double SINK_MAX_DEG = 5.0;

	private RackReleaseVisual() {}

	/** Drop below the seat (blocks, along the ship's -Y) after {@code t} ticks. */
	public static double drop(double t) {
		if (!(t > 0.0) || !Double.isFinite(t)) return 0.0;
		return EJECT_BPT * t + 0.5 * GRAVITY * t * t;
	}

	/**
	 * Weight of the real entity: 0 = drawn glued to the aircraft, 1 = the entity as it is. Starts at
	 * {@code ignite - BLEND_TICKS} (not before 0) and reaches 1 at {@code ignite}; smoothstep (zero slope at both ends).
	 */
	public static double realWeight(double t, int igniteTicks) {
		if (!Double.isFinite(t)) return 1.0;
		double end = Math.max(0, igniteTicks);
		double start = Math.max(0.0, end - BLEND_TICKS);
		if (t >= end) return 1.0;
		if (t <= start) return end <= 0.0 ? 1.0 : 0.0;
		double k = (t - start) / (end - start);
		return k * k * (3.0 - 2.0 * k);
	}

	/** RLV-6: distance slid along the rack axis after {@code t} ticks at {@code slideBpt} (light freefall drag). */
	public static double slide(double t, double slideBpt) {
		if (!(t > 0.0) || !Double.isFinite(t) || !(slideBpt > 0.0) || !Double.isFinite(slideBpt)) return 0.0;
		double d = ColdEject.FREEFALL_DRAG;
		return slideBpt * (1.0 - Math.pow(d, t)) / (1.0 - d);
	}

	public static boolean validSlide(double s) {
		return Double.isFinite(s) && s >= 0.0 && s <= ColdEject.SLIDE_MAX_BPT + 1.0e-6;
	}

	/** Nose sink (deg) after {@code t} ticks of freefall. */
	public static double sinkDeg(double t) {
		if (!(t > 0.0) || !Double.isFinite(t)) return 0.0;
		return Math.min(SINK_MAX_DEG, t * SINK_DEG);
	}

	/** a + (b - a) * w, component-wise. */
	public static double[] mix(double[] a, double[] b, double w) {
		return new double[] { a[0] + (b[0] - a[0]) * w, a[1] + (b[1] - a[1]) * w, a[2] + (b[2] - a[2]) * w };
	}

	/** Decoded packet sanity: finite, axis non-zero, ignite in 0..max. */
	public static boolean valid(double sx, double sy, double sz, double ax, double ay, double az, int ignite, int maxIgnite) {
		if (!Double.isFinite(sx) || !Double.isFinite(sy) || !Double.isFinite(sz)) return false;
		if (!Double.isFinite(ax) || !Double.isFinite(ay) || !Double.isFinite(az)) return false;
		if (ax * ax + ay * ay + az * az < 1.0e-6) return false;
		return ignite >= 0 && ignite <= maxIgnite;
	}
}
