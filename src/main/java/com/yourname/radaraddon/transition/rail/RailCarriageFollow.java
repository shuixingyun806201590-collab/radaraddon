package com.yourname.radaraddon.transition.rail;

/**
 * CVBG-RAIL-1 §3.8 (TK-016 10; gate-1 review H4): the client's shown path position follows the server's progress and
 * never runs ahead of it. Each server sample is (u, v, server game time); the newest one is the target - nothing is
 * extrapolated past it (an extrapolating client overshoots at low TPS and walks back after a sudden stop, the RIG-S2
 * failure). Every client tick the shown position moves toward the target: in the direction of travel only, at most
 * {@link #CATCH_UP}× the sampled speed per tick; stopped (v = 0) it closes the gap at up to {@link #SETTLE_PER_TICK};
 * more than {@link #SNAP} apart it snaps. Samples older than the newest are dropped. Pure; top-level class.
 */
public final class RailCarriageFollow {

	public static final double CATCH_UP = 2.0, SNAP = 4.0, SETTLE_PER_TICK = 0.2, DT = 0.05;

	private double shown = Double.NaN;
	private double target, speed;
	private long sampleTick = Long.MIN_VALUE;

	/** A new sample from the server (synced data changed). False: older than the newest, dropped. */
	public boolean sample(double u, double v, long serverTick) {
		if (sampleTick != Long.MIN_VALUE && serverTick < sampleTick) {
			return false;
		}
		target = u;
		speed = v;
		sampleTick = serverTick;
		if (Double.isNaN(shown)) {
			shown = u;
		}
		return true;
	}

	/** One client tick; returns the shown position (NaN before the first sample). */
	public double tick() {
		if (Double.isNaN(shown)) {
			return shown;
		}
		double gap = target - shown;
		if (Math.abs(gap) > SNAP) {
			shown = target;
			return shown;
		}
		if (speed == 0.0) {
			shown += Math.max(-SETTLE_PER_TICK, Math.min(SETTLE_PER_TICK, gap));
			return shown;
		}
		double max = CATCH_UP * Math.abs(speed) * DT;
		if (speed > 0.0) {
			shown += Math.max(0.0, Math.min(max, gap));
		} else {
			shown += Math.min(0.0, Math.max(-max, gap));
		}
		return shown;
	}

	public double shown() {
		return shown;
	}
}
