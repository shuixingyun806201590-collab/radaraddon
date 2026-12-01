package com.yourname.radaraddon.world;

import java.util.HashMap;

/**
 * VSPEED-3: the chunks one player is owed and has not been sent yet ({@link ChunkSendSpread}). No game types
 * (tools/ai/test_chunk_send_spread.py runs it as it is). Keys as ChunkPos.asLong has them: x in the low half, z in the high.
 * <p>
 * Taken out nearest first (the larger of the two axes to where the player is, then the true distance); never more than
 * MOST in it (one more is refused: the caller sends it at once, as vanilla would). Server thread only.
 */
public final class ChunkSendQueue {
	public static final int MOST = 4096;
	private long[] keys = new long[64];
	private int size;
	private final HashMap<Long, Integer> at = new HashMap<>();

	public static long key(int x, int z) {
		return (x & 0xFFFFFFFFL) | (z & 0xFFFFFFFFL) << 32;
	}

	public static int x(long key) {
		return (int) key;
	}

	public static int z(long key) {
		return (int) (key >>> 32);
	}

	/** Owed from now on. False when full (not taken). True also when it was owed already. */
	public boolean offer(long key) {
		if (at.containsKey(key)) return true;
		if (size >= MOST) return false;
		if (size == keys.length) keys = java.util.Arrays.copyOf(keys, size * 2);
		keys[size] = key;
		at.put(key, size++);
		return true;
	}

	/** Not owed any more (it left the view, or went another way). True when it was owed. */
	public boolean remove(long key) {
		Integer i = at.remove(key);
		if (i == null) return false;
		long last = keys[--size];
		if (i < size) {
			keys[i] = last;
			at.put(last, i);
		}
		return true;
	}

	public boolean contains(long key) {
		return at.containsKey(key);
	}

	public int size() {
		return size;
	}

	public void clear() {
		size = 0;
		at.clear();
	}

	/** Takes out up to `n` of the nearest to chunk (px, pz) into `out`; how many. */
	public int take(int px, int pz, int n, long[] out) {
		int got = 0;
		while (got < n && size > 0) {
			int best = 0;
			long bestRank = Long.MAX_VALUE;
			for (int i = 0; i < size; i++) {
				long dx = Math.abs((long) x(keys[i]) - px), dz = Math.abs((long) z(keys[i]) - pz);
				long rank = Math.max(dx, dz) << 32 | Math.min(0xFFFFFFFFL, dx * dx + dz * dz);
				if (rank < bestRank) {
					bestRank = rank;
					best = i;
				}
			}
			long k = keys[best];
			remove(k);
			out[got++] = k;
		}
		return got;
	}

    /** Landing first, then distance rings, then heading within the same ring. Legacy ordering above is unchanged. */
    public int takeFlight(int px, int pz, double hx, double hz, boolean landing, int lx, int lz, int n, long[] out) {
        int got = 0;
        double length = Math.hypot(hx, hz);
        if (length > 0) { hx /= length; hz /= length; }
        else { hx = 0; hz = 0; }
        while (got < Math.min(n, out.length) && size > 0) {
            int best = 0;
            double bestRank = Double.POSITIVE_INFINITY;
            for (int i = 0; i < size; i++) {
                double dx = (long) x(keys[i]) - px, dz = (long) z(keys[i]) - pz;
                double distance = Math.hypot(dx, dz);
                double angle = distance > 0 ? 1 - (dx * hx + dz * hz) / distance : 0;
                double rank = Math.max(Math.abs(dx), Math.abs(dz)) * 4 + angle + distance * 0.0001;
                if (landing && Math.max(Math.abs((long) x(keys[i]) - lx), Math.abs((long) z(keys[i]) - lz)) <= 2)
                    rank -= 1_000_000;
                if (bestRank > rank) { bestRank = rank; best = i; }
            }
            long key = keys[best];
            remove(key);
            out[got++] = key;
        }
        return got;
    }
}
