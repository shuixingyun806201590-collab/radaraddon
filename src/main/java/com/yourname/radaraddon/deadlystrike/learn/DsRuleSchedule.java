package com.yourname.radaraddon.deadlystrike.learn;

import java.util.HashMap;
import java.util.Map;

/**
 * Stores one rule choice per ship for the current tick and generation.
 * A second call in that same tick returns the stored choice and does not count again.
 * Older ticks or generations are rejected, even when the other coordinate is newer.
 * Own one instance per server world/session; discard it when that session ends.
 * Generations are nonnegative and monotonically increasing within that session.
 * Calls are atomic so simultaneous callers cannot both receive a fresh decision.
 * The fighter nose-gun path calls this through DsLearnPilot.
 */
public final class DsRuleSchedule {

	private final Map<Long, DsRuleDecision> decisions = new HashMap<>();
	private final Map<Long, Integer> taken = new HashMap<>();
	private final Map<Long, Long> retiredAt = new HashMap<>();
	private boolean closed;

	/** Later calls on this instance return null and cannot revive an in-flight request. */
	public synchronized void close() {
		closed = true;
	}

	/** Same-tick calls after retirement stay rejected. A later tick may decide again. */
	public synchronized void retire(long shipId, long gameTime) {
		if (closed || shipId <= 0L || gameTime < 0L) {
			return;
		}
		retiredAt.merge(shipId, gameTime, Math::max);
	}

	/** Returns null for invalid, stale, closed, or retired requests without changing the stored decision. */
	public synchronized DsRuleDecision decide(long shipId, long gameTime, int generation, boolean lost, boolean threatened,
			boolean closing, boolean gunReady, boolean aligned, boolean ammo, double range) {
		if (closed || shipId <= 0L || gameTime < 0L || generation < 0) {
			return null;
		}
		Long retired = retiredAt.get(shipId);
		if (retired != null) {
			if (gameTime <= retired.longValue()) {
				return null;
			}
			retiredAt.remove(shipId);
		}
		DsRuleDecision seen = decisions.get(shipId);
		if (seen != null) {
			if (gameTime < seen.gameTime || generation < seen.generation) {
				return null;
			}
			if (gameTime == seen.gameTime && generation == seen.generation) {
				return new DsRuleDecision(shipId, gameTime, generation, seen.action, false);
			}
		}
		DsRuleAction chosen = DsRuleBaseline.choose(lost, threatened, closing, gunReady, aligned, ammo, range);
		DsRuleDecision decision = new DsRuleDecision(shipId, gameTime, generation, chosen, true);
		decisions.put(shipId, decision);
		int count = taken.getOrDefault(shipId, 0);
		taken.put(shipId, count == Integer.MAX_VALUE ? count : count + 1);
		return decision;
	}

	public synchronized int taken(long shipId) {
		Integer n = taken.get(shipId);
		return n == null ? 0 : n;
	}
}
