package com.yourname.radaraddon.dhground;

/**
 * PL-024 B: how fast and which way the one who looks moves over the ground, from where it has been by the clock. No
 * game types (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * Not from one tick's step: a client's ticks stretch and bunch, and the camera's place is a frame's, which is older
 * than the tick by a time that changes from one to the next (and with fewer frames than ticks it is the same place
 * several ticks running). Over a good half second those errors are small against the way made.
 */
public final class DhGroundMotion {
	private static final int KEPT = 32;
	/** ns: what is looked back over, at the least; and the most that may lie between two places for them to be one journey. */
	private static final long SPAN = 600_000_000L, GAP = 2_000_000_000L;
	/** ns: a place that has not changed is taken down again only after this (a frame that has not come yet is not standing still). */
	private static final long SAME = 250_000_000L;
	/** m/s: faster than anything flies; a step like that is a teleport. */
	private static final double JUMP = 1500;
	private final long[] at = new long[KEPT];
	private final double[] xs = new double[KEPT], zs = new double[KEPT];
	private int next, kept;
	public double x, z, vx, vz;

	public void forget() {
		kept = 0;
		vx = vz = 0;
	}

	public void add(long now, double x, double z) {
		if (kept > 0) {
			int last = (next - 1 + KEPT) % KEPT;
			double dt = (now - at[last]) / 1e9, step = Math.hypot(x - xs[last], z - zs[last]);
			if (now - at[last] > GAP || dt > 0 && step / dt > JUMP || dt <= 0 && step > 64) forget();
			// (two in the same instant say nothing more than one; nor does the same place again, unless it has been that for a while)
			else if (dt < 0.02 || step < 1e-4 && now - at[last] < SAME) {
				this.x = x;
				this.z = z;
				return;
			}
		}
		this.x = x;
		this.z = z;
		at[next] = now;
		xs[next] = x;
		zs[next] = z;
		next = (next + 1) % KEPT;
		if (kept < KEPT) kept++;
		// the oldest place that is not older than it need be
		int from = -1;
		for (int k = 1; k < kept; k++) {
			int i = (next - 1 - k + 2 * KEPT) % KEPT;
			from = i;
			if (now - at[i] >= SPAN) break;
		}
		if (from < 0 || now - at[from] < SPAN / 2) {
			vx = vz = 0;
			return;
		}
		double dt = (now - at[from]) / 1e9;
		vx = (x - xs[from]) / dt;
		vz = (z - zs[from]) / dt;
	}

	public double speed() {
		return Math.hypot(vx, vz);
	}
}
