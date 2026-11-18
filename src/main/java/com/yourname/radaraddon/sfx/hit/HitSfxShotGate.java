package com.yourname.radaraddon.sfx.hit;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * SFX-HIT-1 per-round gate (server thread only; card 3.1, 2.6 "one round reports many skips"): a round that just
 * ricocheted / penetrated / stopped stays quiet on SURFACE for {@link #QUIET_TICKS} ticks, SURFACE hits of one round are
 * {@link #QUIET_TICKS}+1 ticks apart, and SURFACE below {@link #MIN_SURFACE_SPEED} blocks/tick is dropped.
 * Key = (dimension, entity id); cleared on server stop / level unload.
 */
public final class HitSfxShotGate {
	public static final int QUIET_TICKS = 3;
	public static final double MIN_SURFACE_SPEED = 1.0;
	public static final long FORGET_TICKS = 160;

	private final Map<String, Long> last = new HashMap<>();

	private static String key(String dimension, int entityId) { return dimension + "#" + entityId; }

	/** @return true = report this one (and remember it). */
	public boolean allow(String dimension, int entityId, HitSfxKind kind, double speedBlocksPerTick, long tick) {
		String k = key(dimension, entityId);
		if (kind == HitSfxKind.SURFACE) {
			if (speedBlocksPerTick < MIN_SURFACE_SPEED) return false;
			Long prev = last.get(k);
			if (prev != null && tick - prev <= QUIET_TICKS && tick >= prev) return false;
		}
		last.put(k, tick);
		return true;
	}

	public void forget(String dimension, int entityId) { last.remove(key(dimension, entityId)); }

	/** Drop rounds not seen for {@link #FORGET_TICKS}. */
	public void prune(long tick) {
		for (Iterator<Map.Entry<String, Long>> it = last.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<String, Long> e = it.next();
			if (tick - e.getValue() > FORGET_TICKS || e.getValue() > tick) it.remove();
		}
	}

	/** Drop everything of one dimension (level unload). */
	public void clearDimension(String dimension) { last.keySet().removeIf(k -> k.startsWith(dimension + "#")); }

	public void clear() { last.clear(); }

	public int size() { return last.size(); }
}
