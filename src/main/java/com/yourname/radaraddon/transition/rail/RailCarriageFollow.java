package com.yourname.radaraddon.transition.rail;

/**
 * CVBG-RAIL-1 §3.8 (TK-016 10, RIG-S2 lesson): the client's shown path position follows the server's progress instead
 * of running its own 20 Hz clock. Each server sample is (u, v, server game time). Every client tick the server's
 * position is predicted as u + v·(estimated server time − sample time) - the estimate advances one tick per client tick
 * and never runs more than {@link #AHEAD_TICKS} past the newest sample - and the shown position moves toward it:
 * only in the direction of travel, at most {@link #CATCH_UP}× the travel speed per tick (a shown position ahead of the
 * prediction waits); stopped, it settles at up to {@link #SETTLE_PER_TICK}; more than {@link #SNAP} apart, it snaps.
 * Pure; top-level class.
 */
public final class RailCarriageFollow {

	public static final double CATCH_UP = 2.0, SNAP = 4.0, SETTLE_PER_TICK = 0.05, DT = 0.05;
	public static final int AHEAD_TICKS = 4;

	private double shown = Double.NaN;
	private double sampleU, sampleV;
	private long sampleTick = Long.MIN_VALUE;
	/** Estimated server time (ticks) on this client. */
	private double serverNow = Double.NaN;

	/** A new sample from the server (synced data changed). */
	public void sample(double u, double v, long serverTick) {
		if (sampleTick != Long.MIN_VALUE && serverTick < sampleTick) {
			return; // out of order: older than what we have
		}
		sampleU = u;
		sampleV = v;
		sampleTick = serverTick;
		if (Double.isNaN(serverNow) || serverNow < serverTick) {
			serverNow = serverTick;
		}
		if (Double.isNaN(shown)) {
			shown = u;
		}
	}

	/** One client tick; returns the shown position. */
	public double tick() {
		if (Double.isNaN(shown)) {
			return shown;
		}
		serverNow = Math.min(serverNow + 1.0, sampleTick + AHEAD_TICKS);
		double predicted = sampleU + sampleV * (serverNow - sampleTick) * DT;
		double gap = predicted - shown;
		if (Math.abs(gap) > SNAP) {
			shown = predicted;
			return shown;
		}
		if (sampleV == 0.0) {
			shown += Math.max(-SETTLE_PER_TICK, Math.min(SETTLE_PER_TICK, gap));
			return shown;
		}
		double max = CATCH_UP * Math.abs(sampleV) * DT;
		if (sampleV > 0.0) {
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
