package com.yourname.radaraddon.refuel;

/**
 * AR-1: when a probe catches the drogue, when it is pushed in far enough to take fuel, and when it lets go. Everything in
 * the tanker's frame, so two aircraft both doing 105 m/s (5 blocks a tick each) only show their relative motion.
 * <ul>
 * <li>{@link #capture}: the probe tip's path relative to the drogue ({@code p0 - m0} to {@code p1 - m1}) crosses the
 * mouth's plane from the open side within {@link #R_CAPTURE} of the axis, the probe points into the mouth within
 * {@link #ANGLE_IN}, and the closing speed - from the two ships' velocities, never from position differences (two ships
 * read in one tick may be a physics frame apart), plus the drogue's own swing {@code (m1 - m0) / DT} (computed, so free
 * of that noise) - is at least {@link #V_MIN_IN}; too fast or sweeping past bounces.</li>
 * <li>{@link #hold}: in a fixed order - an end gone, too fast, pulled past the trailing length, too close, too far off the
 * hose's line - lets go; otherwise pushed in {@link #PUSH_ON} starts the fuel, below {@link #PUSH_OFF} stops it.</li>
 * </ul>
 * Results are {@code int} constants. Top-level class; no game classes.
 */
public final class DockWindow {
	private DockWindow() {}

	public static final int CAP_NONE = 0, CAP_CONTACT = 1, CAP_BOUNCE = 2;
	public static final int HOLD = 10, TRANSFER = 11;
	public static final int DROP_GONE = 20, DROP_FAST = 21, DROP_FAR = 22, DROP_NEAR = 23, DROP_ANGLE = 24;
	/** Let go because the receiver is full ({@link RefuelReel#noteFlow}; user 11-14) - a reason for the HUD and the log. */
	public static final int DROP_FULL = 25;

	/** Catch radius around the drogue's axis at its mouth (blocks). */
	public static final double R_CAPTURE = 1.2;
	/** The probe pointing into the mouth within this; the probe off the hose's line within this while attached. */
	public static final double ANGLE_IN = Math.toRadians(30.0), ANGLE_HOLD = Math.toRadians(35.0);
	/** Closing speed window (m/s), and the most relative speed while in the mouth or attached. */
	public static final double V_MIN_IN = 0.3, V_MAX_IN = 5.0, V_MAX_HOLD = 5.0;
	/** Pulled this far past the trailing length lets go; closer than {@link #CHORD_MIN} to the exit lets go (blocks). */
	public static final double FAR_MARGIN = 0.5, CHORD_MIN = 12.0;
	/** Push-in to start / keep taking fuel (blocks). */
	public static final double PUSH_ON = 1.0, PUSH_OFF = 0.5;

	/**
	 * @param m0 the drogue's mouth last tick, {@code m1} this tick; {@code a} its opening direction this tick
	 * @param p0 the probe tip last tick, {@code p1} this tick; {@code f} the probe's pointing (unit)
	 * @param vRel the receiver's velocity at the tip minus the tanker's at the drogue (from the ships, not positions);
	 *             the drogue's swing between {@code m0} and {@code m1} is taken off here
	 * @param tankerId the pod's ship, 0 for none; {@code receiverId} likewise - the same ship never docks with itself
	 */
	public static int capture(double[] m0, double[] m1, double[] a, double[] p0, double[] p1, double[] f, double[] vRel,
			long tankerId, long receiverId, int reelState, int cooldown, boolean drogueGrounded) {
		if (reelState != RefuelReel.TRAILING || cooldown > 0 || drogueGrounded) {
			return CAP_NONE;
		}
		if (tankerId != 0L && receiverId == tankerId) {
			return CAP_NONE;
		}
		double[] r0 = HoseShape.sub(p0, m0);
		double[] r1 = HoseShape.sub(p1, m1);
		double h0 = HoseShape.dot(r0, a), h1 = HoseShape.dot(r1, a);
		if (!(h0 > 0.0 && h1 <= 0.0)) {
			return CAP_NONE;
		}
		double t = h0 / (h0 - h1);
		double[] r = {r0[0] + (r1[0] - r0[0]) * t, r0[1] + (r1[1] - r0[1]) * t, r0[2] + (r1[2] - r0[2]) * t};
		double along = HoseShape.dot(r, a);
		double[] lateral = {r[0] - a[0] * along, r[1] - a[1] * along, r[2] - a[2] * along};
		if (!(HoseShape.len(lateral) <= R_CAPTURE)) {
			return CAP_NONE;
		}
		if (!(HoseShape.angle(f, HoseShape.scale(a, -1.0)) <= ANGLE_IN)) {
			return CAP_NONE;
		}
		double k = 1.0 / HoseSwing.DT;
		double[] vr = {vRel[0] - (m1[0] - m0[0]) * k, vRel[1] - (m1[1] - m0[1]) * k, vRel[2] - (m1[2] - m0[2]) * k};
		double closure = -HoseShape.dot(vr, a);
		if (!(closure >= V_MIN_IN)) {
			return CAP_NONE;
		}
		if (closure > V_MAX_IN || HoseShape.len(vr) > V_MAX_HOLD) {
			return CAP_BOUNCE;
		}
		return CAP_CONTACT;
	}

	/**
	 * @param trailChord the current free hose's chord at full length; {@code c} its direction (unit) - both from the live
	 *                   shape, so they follow the tanker's speed
	 * @param wasTransferring last tick's answer was {@link #TRANSFER} (the push-in hysteresis)
	 */
	public static int hold(double[] exit, double[] p, double trailChord, double[] c, double[] vRel, boolean bothPresent,
			boolean wasTransferring) {
		if (!bothPresent || !HoseShape.finite(p) || !HoseShape.finite(vRel)) {
			return DROP_GONE;
		}
		if (HoseShape.len(vRel) > V_MAX_HOLD) {
			return DROP_FAST;
		}
		double[] e = HoseShape.sub(p, exit);
		double chord = HoseShape.len(e);
		if (chord > trailChord + FAR_MARGIN) {
			return DROP_FAR;
		}
		if (chord < CHORD_MIN) {
			return DROP_NEAR;
		}
		if (HoseShape.angle(e, c) > ANGLE_HOLD) {
			return DROP_ANGLE;
		}
		double push = trailChord - chord;
		return (wasTransferring ? push >= PUSH_OFF : push >= PUSH_ON) ? TRANSFER : HOLD;
	}
}
