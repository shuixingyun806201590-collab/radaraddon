package com.yourname.radaraddon.world;

import java.util.HashMap;

/**
 * VSPEED-3b: the chunks sent to one player ahead of its view ({@link ChunkSendAhead}), and whether each is still as it was
 * sent ("clean"). No game types (tools/ai/test_chunk_send_spread.py runs it as it is). Keys as ChunkPos.asLong has them.
 * <p>
 * A chunk sent ahead is not in vanilla's view of the player yet, so the client gets none of its block, block entity or light
 * updates: anything that changes in it on the server (a block, light, it is unloaded) makes it dirty, and vanilla's own send
 * when it comes into view is then let through. Only a clean one's send is spared (AIRC review 11-23).
 */
public final class ChunkAheadTable {
	/** What {@link #take} found. */
	public static final int ABSENT = -1, DIRTY = 0, CLEAN = 1;
	private final HashMap<Long, Boolean> sent = new HashMap<>();

	public void sent(long key) {
		sent(key, true);
	}

	/**
	 * Sent ahead; `clean` false: as good as changed already (Fable review 11-23: a chunk with block entities; mods sync those
	 * by their own packets to the players vanilla tracks the chunk for, which a player it was sent ahead to is not, and those
	 * changes never come by a block change), so vanilla's own send of it is let through.
	 */
	public void sent(long key, boolean clean) {
		sent.put(key, clean);
	}

	/** The cache radius to tell a player's client when it is in another world now: vanilla's view if one of ours was told (the client keeps the last radius it was told), else none (-1). */
	public static int radiusForNewWorld(int radiusTold, int view) {
		return radiusTold != 0 ? view : -1;
	}

	public boolean has(long key) {
		return sent.containsKey(key);
	}

	/** Something in it changed on the server. */
	public void dirty(long key) {
		sent.computeIfPresent(key, (k, v) -> Boolean.FALSE);
	}

	/** Vanilla sends it now (it came into view): no longer ours. */
	public int take(long key) {
		Boolean v = sent.remove(key);
		return v == null ? ABSENT : v ? CLEAN : DIRTY;
	}

	public void remove(long key) {
		sent.remove(key);
	}

	public long[] keys() {
		long[] out = new long[sent.size()];
		int i = 0;
		for (Long k : sent.keySet()) out[i++] = k;
		return out;
	}

	public int size() {
		return sent.size();
	}

	public void clear() {
		sent.clear();
	}

	/**
	 * Chunks to send ahead of a player in chunk (px, pz) going (hx, hz) (any length): ahead of it (along > 0), no more than
	 * `lateral` chunks to either side of the way, within `radius - 1` chunks (the client's cache radius, the larger axis), and
	 * beyond `view` (vanilla's view; the caller still asks vanilla's own test). Nearest first.
	 */
	public static long[] ahead(int px, int pz, double hx, double hz, int view, int radius, int lateral) {
		double h = Math.sqrt(hx * hx + hz * hz);
		if (!(h > 1e-9) || radius <= view) return new long[0];
		double ux = hx / h, uz = hz / h;
		int r = radius - 1, n = 0;
		long[] rank = new long[(2 * r + 1) * (2 * r + 1)];
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				if (Math.max(Math.abs(dx), Math.abs(dz)) <= view) continue;
				double along = dx * ux + dz * uz, side = -dx * uz + dz * ux;
				if (along <= 0 || Math.abs(side) > lateral) continue;
				long d2 = (long) dx * dx + (long) dz * dz;
				rank[n++] = d2 << 32 | (long) (dx + r) << 16 | (dz + r);
			}
		}
		java.util.Arrays.sort(rank, 0, n);
		long[] out = new long[n];
		for (int i = 0; i < n; i++) out[i] = ChunkSendQueue.key(px + (int) (rank[i] >> 16 & 0xFFFF) - r, pz + (int) (rank[i] & 0xFFFF) - r);
		return out;
	}
}
