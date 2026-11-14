package com.yourname.radaraddon.rappel;

import com.yourname.radaraddon.crane.CraneRopeClimbMath;

/**
 * RP-1 r2 (user 11-10: on a moving helicopter the player must stay on the rope, and a server must not differ from single
 * player): where one rappel rope hung in the last {@link #TICKS} server ticks (its top, world, and its length). A player's
 * position reaches the server one round trip (plus the client's ship interpolation) after the client placed it on the
 * rope as the client saw the ship - on a moving ship the rope has moved on by then, so the server measures the player
 * against the rope as it was over that time ({@link #distance}), not only as it is now. Single player has no round trip,
 * which is why the plain check only failed on servers. Server side only; pure (offline tests). Top-level class.
 */
public final class RappelTrail {

	/** Two seconds of server ticks. */
	public static final int TICKS = 40;

	private final double[] x = new double[TICKS], y = new double[TICKS], z = new double[TICKS], len = new double[TICKS];
	private int count, head = -1;

	/** This tick's rope: top (world) and length. */
	public void record(double tx, double ty, double tz, double length) {
		head = (head + 1) % TICKS;
		x[head] = tx;
		y[head] = ty;
		z[head] = tz;
		len[head] = length;
		count = Math.min(count + 1, TICKS);
	}

	public void clear() {
		count = 0;
		head = -1;
	}

	public int size() {
		return count;
	}

	/**
	 * The smallest distance from the player's body axis (feet at {@code feet}) to the rope as it hung in the newest
	 * {@code ticks} records (at least the newest); infinite with no record.
	 */
	public double distance(double[] feet, int ticks) {
		double best = Double.POSITIVE_INFINITY;
		int n = Math.min(Math.max(1, ticks), count);
		for (int k = 0; k < n; k++) {
			int i = Math.floorMod(head - k, TICKS);
			if (len[i] <= 0.0) {
				continue;
			}
			double d = CraneRopeClimbMath.toPlayer(new double[] {x[i], y[i], z[i]}, new double[] {x[i], y[i] - len[i], z[i]}, feet)[2];
			best = Math.min(best, d);
		}
		return best;
	}

	/**
	 * RP-1 r3, server: climbing off at the rope's top - in any of the newest {@code ticks} records the head ({@code feet} +
	 * {@code height}) was at the top (RappelMath.atTop) and the body axis within RappelMath.TOP_REACH + 0.2 of the rope's
	 * line, not more than a body above it. The player is still on the rope then, off its line (RappelMath.topOut).
	 */
	public boolean nearTop(double[] feet, double height, int ticks) {
		int n = Math.min(Math.max(1, ticks), count);
		double reach = RappelMath.TOP_REACH + 0.2;
		for (int k = 0; k < n; k++) {
			int i = Math.floorMod(head - k, TICKS);
			if (len[i] <= 0.0 || !RappelMath.atTop(feet[1] + height, y[i]) || feet[1] > y[i] + height) {
				continue;
			}
			double dx = feet[0] - x[i], dz = feet[2] - z[i];
			if (dx * dx + dz * dz <= reach * reach) {
				return true;
			}
		}
		return false;
	}

	/** A client can get several ship transforms in one tick (network jitter): its player then drops this many ticks of it. */
	public static final int SPAN = 3;

	/**
	 * How far the rope's top dropped within any {@link #SPAN} ticks of the newest {@code ticks} records (>= 0): a
	 * helicopter coming down takes the player down with it, by up to SPAN ticks of its drop in one client tick.
	 */
	public double descent(int ticks) {
		double best = 0.0;
		int n = Math.min(Math.max(1, ticks), count);
		for (int k = 0; k + 1 < n; k++) {
			int i = Math.floorMod(head - k, TICKS);
			for (int m = 1; m <= SPAN && k + m < n; m++) {
				int j = Math.floorMod(head - k - m, TICKS);
				best = Math.max(best, y[j] - y[i]);
			}
		}
		return best;
	}
}
