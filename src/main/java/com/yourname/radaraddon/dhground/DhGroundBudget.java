package com.yourname.radaraddon.dhground;

/**
 * PL-024 B: how many tiles a second the server works out for one player, whatever that player's client asks for. A
 * bucket that fills at `perSecond` and holds two seconds' worth. No game types.
 * <p>
 * DH-B2-P0: it starts with `first` in it (one lane's tiles), so that the first asks when one takes off are not turned
 * away; that is not filled up again beyond two seconds' worth once spent.
 */
public final class DhGroundBudget {
	private double have;
	private long at = Long.MIN_VALUE;

	/** May one more be had now? Takes it if so. */
	public boolean take(long nowNanos, int perSecond) {
		return take(nowNanos, perSecond, perSecond);
	}

	/** The same, with `first` in the bucket to begin with. */
	public boolean take(long nowNanos, int perSecond, int first) {
		double most = perSecond * 2.0;
		if (at == Long.MIN_VALUE) have = Math.max(perSecond, first);
		else if (have < most) have = Math.min(most, have + Math.max(0, nowNanos - at) / 1e9 * perSecond);
		at = nowNanos;
		if (have < 1) return false;
		have -= 1;
		return true;
	}
}
