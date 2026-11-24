package com.yourname.radaraddon.dhground;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;

/**
 * FAR-MESH truth (Fable 11-24), what holds no game types: a world's truth kept a tile ({@link DhGroundTile#truth}'s values),
 * never going back (a sample read once keeps its colour though its chunk is gone again), bounded (the farthest tiles from the
 * players go first; past that, and after a restart, the rules' colours again until read anew), and what a player is sent of
 * tiles that gained truth, at most PUSH_PER_SECOND, each tile once however often it gains. Server thread.
 */
public final class DhGroundTruthCache {
	public static final int MOST = 4096;
	public static final double PUSH_PER_SECOND = 8;
	private final Map<Long, int[]> kept = new HashMap<>();

	/** `fresh` (a tile's samples read now, 0 where not) into what is kept for `key`; true if a sample had no truth before. */
	public boolean merge(long key, int[] fresh) {
		if (fresh == null) return false;
		int[] was = kept.get(key);
		boolean gained = false;
		if (was == null) {
			for (int v : fresh) if (v != 0) {
				gained = true;
				break;
			}
			if (gained) kept.put(key, fresh.clone());
			return gained;
		}
		for (int i = 0; i < was.length && i < fresh.length; i++) if (was[i] == 0 && fresh[i] != 0) {
			was[i] = fresh[i];
			gained = true;
		}
		return gained;
	}

	/** What is kept for `key` (not to be changed), or null. */
	public int[] get(long key) {
		return kept.get(key);
	}

	public int size() {
		return kept.size();
	}

	public void clear() {
		kept.clear();
	}

	/** Over MOST: the tiles farthest from the nearest of the places (xs, zs) go, down to 9 in 10 of MOST; how many went. */
	public int trim(double[] xs, double[] zs) {
		if (kept.size() <= MOST) return 0;
		int n = kept.size(), go = n - MOST * 9 / 10, i = 0;
		long[] keys = new long[n];
		double[] far = new double[n];
		for (long key : kept.keySet()) {
			int tier = DhGroundTile.keyTier(key);
			double cx = DhGroundTile.centre(tier, DhGroundTile.keyX(key)), cz = DhGroundTile.centre(tier, DhGroundTile.keyZ(key)), d = Double.MAX_VALUE;
			for (int p = 0; p < xs.length; p++) d = Math.min(d, Math.max(Math.abs(cx - xs[p]), Math.abs(cz - zs[p])));
			keys[i] = key;
			far[i++] = d;
		}
		Integer[] order = new Integer[n];
		for (int k = 0; k < n; k++) order[k] = k;
		java.util.Arrays.sort(order, (a, b) -> Double.compare(far[b], far[a]));
		for (int k = 0; k < go; k++) kept.remove(keys[order[k]]);
		return go;
	}

	/** A player's tiles to send again with their truth: each once while waiting, at most PUSH_PER_SECOND (a token bucket). */
	public static final class Pushes {
		private final LinkedHashSet<Long> waiting = new LinkedHashSet<>();
		private double tokens = PUSH_PER_SECOND;
		private long at;
		public long merged;

		public void offer(long key) {
			if (!waiting.add(key)) merged++;
		}

		public int waiting() {
			return waiting.size();
		}

		/** The tiles that may go now (nanoseconds `now`). */
		public long[] take(long now) {
			if (at != 0) tokens = Math.min(PUSH_PER_SECOND, tokens + (now - at) / 1e9 * PUSH_PER_SECOND);
			at = now;
			int n = (int) Math.min(tokens, waiting.size());
			long[] out = new long[n];
			Iterator<Long> it = waiting.iterator();
			for (int i = 0; i < n; i++) {
				out[i] = it.next();
				it.remove();
			}
			tokens -= n;
			return out;
		}
	}
}
