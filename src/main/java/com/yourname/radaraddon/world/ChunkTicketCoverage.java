package com.yourname.radaraddon.world;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/**
 * Which chunk holders each ticket group keeps alive (CZ-3 census; pure, no Minecraft types, runs off the server thread).
 * <p>
 * Vanilla's ticket tracker gives every position min over tickets of (ticket level + Chebyshev distance), propagated over the
 * 8 neighbours one level per step (ChunkTracker); a holder exists while that level is at most 44 (ChunkLevel.MAX_LEVEL, the
 * outer 11 levels load the chunk only to EMPTY..LIGHT status, still a disk read) and the chunk is FULL at 33 or less. So one
 * group covers the union of squares of radius (limit - level) round its tickets. For each group this computes how many
 * positions it covers and how many only it covers ("exclusive": what would go if that group's tickets went).
 * <p>
 * Usage: {@link #add} every ticket (group, packed chunk pos, level), then {@link #compute} per level limit and read
 * {@link #union}, {@link #covered}, {@link #exclusive}. Positions are ChunkPos.asLong packed (x low, z high).
 */
public final class ChunkTicketCoverage {
	public static final int MAX_LEVEL = 44, FULL_LEVEL = 33;

	private final Long2IntOpenHashMap[] minLevel;
	/** Results of the last {@link #compute}. */
	public long union;
	public final long[] covered, exclusive;

	public ChunkTicketCoverage(int groups) {
		minLevel = new Long2IntOpenHashMap[groups];
		for (int g = 0; g < groups; g++) {
			minLevel[g] = new Long2IntOpenHashMap();
			minLevel[g].defaultReturnValue(Integer.MAX_VALUE);
		}
		covered = new long[groups];
		exclusive = new long[groups];
	}

	public int groups() {
		return minLevel.length;
	}

	public void add(int group, long pos, int level) {
		Long2IntOpenHashMap m = minLevel[group];
		if (level < m.get(pos)) m.put(pos, level);
	}

	/** Coverage of every group at {@code limit} (MAX_LEVEL: holders; FULL_LEVEL: full chunks). */
	public void compute(int limit) {
		int groups = minLevel.length;
		Long2IntOpenHashMap count = new Long2IntOpenHashMap();
		Long2IntOpenHashMap owner = new Long2IntOpenHashMap();
		for (int g = 0; g < groups; g++) {
			Long2IntOpenHashMap reach = reach(minLevel[g], limit);
			covered[g] = reach.size();
			for (Long2IntMap.Entry e : reach.long2IntEntrySet()) {
				long p = e.getLongKey();
				if (count.addTo(p, 1) == 0) owner.put(p, g);
			}
		}
		java.util.Arrays.fill(exclusive, 0);
		for (Long2IntMap.Entry e : count.long2IntEntrySet()) {
			if (e.getIntValue() == 1) exclusive[owner.get(e.getLongKey())]++;
		}
		union = count.size();
	}

	/** Position -> remaining radius (limit - level field) for every position the sources reach; bucket BFS, largest radius first. */
	static Long2IntOpenHashMap reach(Long2IntOpenHashMap sources, int limit) {
		Long2IntOpenHashMap best = new Long2IntOpenHashMap();
		best.defaultReturnValue(-1);
		int top = -1;
		for (Long2IntMap.Entry e : sources.long2IntEntrySet()) top = Math.max(top, limit - e.getIntValue());
		if (top < 0) return best;
		LongArrayList[] bucket = new LongArrayList[top + 1];
		for (int r = 0; r <= top; r++) bucket[r] = new LongArrayList();
		for (Long2IntMap.Entry e : sources.long2IntEntrySet()) {
			int r = limit - e.getIntValue();
			long p = e.getLongKey();
			if (r < 0 || r <= best.get(p)) continue;
			best.put(p, r);
			bucket[r].add(p);
		}
		for (int r = top; r > 0; r--) {
			LongArrayList list = bucket[r];
			for (int i = 0; i < list.size(); i++) {
				long p = list.getLong(i);
				if (best.get(p) != r) continue; // raised again after it was queued
				int x = (int) p, z = (int) (p >>> 32);
				for (int dx = -1; dx <= 1; dx++)
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dz == 0) continue;
						long n = pack(x + dx, z + dz);
						if (best.get(n) < r - 1) {
							best.put(n, r - 1);
							bucket[r - 1].add(n);
						}
					}
			}
			bucket[r] = null;
		}
		return best;
	}

	public static long pack(int x, int z) {
		return (x & 0xffffffffL) | ((z & 0xffffffffL) << 32);
	}
}
