package com.yourname.radaraddon.sfx.hit;

import java.util.HashMap;
import java.util.Map;

/**
 * SFX-HIT-1 per-round gate (server thread only; card 3.1, 2.6 "one round reports many skips", r7 user 11-18):
 * <ul>
 * <li>one report per round per tick (a round punching through several blocks in one tick = one sound);</li>
 * <li>a round that ricocheted / penetrated / stopped on steel keeps only its <b>first landing</b> after that
 *     ({@link #SURFACE_AFTER_MAIN} = 1); a round whose first hit was already a surface (dirt, stone, water) keeps that hit
 *     plus its first landing ({@link #SURFACE_MAX} = 2); later skips along the ground are silent;</li>
 * <li>SURFACE hits of one round are {@link #QUIET_TICKS}+1 ticks apart, and SURFACE below {@link #MIN_SURFACE_SPEED}
 *     blocks/tick is dropped.</li>
 * </ul>
 * Key = (dimension, entity id); cleared on server stop / level unload.
 */
public final class HitSfxShotGate {
	public static final int QUIET_TICKS = 3;
	public static final double MIN_SURFACE_SPEED = 1.0;
	public static final long FORGET_TICKS = 160;
	public static final int SURFACE_AFTER_MAIN = 1;
	public static final int SURFACE_MAX = 2;

	/** Per round: [last tick, surfaces reported, surfaces reported since the last main hit, had a main hit (0/1)]. */
	private final Map<String, long[]> rounds = new HashMap<>();

	private static String key(String dimension, int entityId) { return dimension + "#" + entityId; }

	/** @return true = report this one (and remember it). */
	public boolean allow(String dimension, int entityId, HitSfxKind kind, double speedBlocksPerTick, long tick) {
		String k = key(dimension, entityId);
		long[] r = rounds.get(k);
		if (r != null && r[0] == tick) return false;                  // one per round per tick
		if (kind == HitSfxKind.SURFACE) {
			if (speedBlocksPerTick < MIN_SURFACE_SPEED) return false;
			if (r != null) {
				if (tick - r[0] <= QUIET_TICKS && tick >= r[0]) return false;
				if (r[3] == 1 ? r[2] >= SURFACE_AFTER_MAIN : r[1] >= SURFACE_MAX) return false;   // first landing only
			}
		}
		if (r == null) {
			r = new long[4];
			rounds.put(k, r);
		}
		r[0] = tick;
		if (kind == HitSfxKind.SURFACE) {
			r[1]++;
			r[2]++;
		} else if (!kind.flyby()) {
			r[3] = 1;
			r[2] = 0;   // a new main hit (e.g. ricochet, then penetration) gets its own first landing
		}
		return true;
	}

	public void forget(String dimension, int entityId) { rounds.remove(key(dimension, entityId)); }

	/** Drop rounds not seen for {@link #FORGET_TICKS}. */
	public void prune(long tick) {
		rounds.entrySet().removeIf(e -> tick - e.getValue()[0] > FORGET_TICKS || e.getValue()[0] > tick);
	}

	/** Drop everything of one dimension (level unload). */
	public void clearDimension(String dimension) { rounds.keySet().removeIf(k -> k.startsWith(dimension + "#")); }

	public void clear() { rounds.clear(); }

	public int size() { return rounds.size(); }
}
