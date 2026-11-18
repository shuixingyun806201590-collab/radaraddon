package com.yourname.radaraddon.dhground;

/**
 * PL-024 B: how many tiles a second the server works out for one player, whatever that player's client asks for. A
 * bucket that fills at `perSecond` and holds two seconds' worth. No game types.
 */
public final class DhGroundBudget {
	private double have;
	private long at = Long.MIN_VALUE;

	/** May one more be had now? Takes it if so. */
	public boolean take(long nowNanos, int perSecond) {
		if (at == Long.MIN_VALUE) have = perSecond;
		else have = Math.min(perSecond * 2.0, have + Math.max(0, nowNanos - at) / 1e9 * perSecond);
		at = nowNanos;
		if (have < 1) return false;
		have -= 1;
		return true;
	}
}
