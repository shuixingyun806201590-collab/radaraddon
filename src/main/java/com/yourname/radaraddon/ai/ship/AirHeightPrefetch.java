package com.yourname.radaraddon.ai.ship;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.function.IntBinaryOperator;

/**
 * PERF-2b (spark 11-03, CampaignTerrain.genHeight under clearStep / airHeight 1.51 % of the busy server thread): worker answers
 * for generator surface columns (WORLD_SURFACE_WG) of one world, keyed by the exact block column. A column is only ever offered
 * for a cell centre the campaign will probe (the virtual aircraft's next airHeight cell, or a deferred one); when genHeight then
 * misses its memo it takes the worker's answer instead of building a noise column on the server thread. The worker rebuilds the
 * reviewed vanilla generator (ShipDepthWorker), so its answer is the live generator's: the first SELF_CHECK answers and one in
 * CHECK_EVERY after are compared with the live generator, and one difference drops every answer and the worker for this world.
 * Bounded (LIMIT answers, LIMIT queued). No Minecraft types (offline tests run it as is). Server thread. Top-level class.
 */
public final class AirHeightPrefetch {
	public static final int ABSENT = Integer.MIN_VALUE, LIMIT = 1024, SELF_CHECK = 64, CHECK_EVERY = 256;
	/** Exact keys for |x|, |z| < 2^25 (the world border is 3e7). */
	static final int RANGE = 1 << 25;
	final int capture;
	private final LinkedHashMap<Long, Integer> ready = new LinkedHashMap<>();
	private final HashSet<Long> queued = new HashSet<>();
	private boolean off;
	public long offered, answered, served, checks, mismatches, evicted, failed;

	public AirHeightPrefetch(int capture) {
		this.capture = capture;
		off = capture <= 0;
	}

	static boolean inRange(int x, int z) {
		return x > -RANGE && x < RANGE && z > -RANGE && z < RANGE;
	}

	static long key(int x, int z) {
		return ((long) x & 0x3FFFFFFL) | (((long) z & 0x3FFFFFFL) << 26);
	}

	public boolean off() {
		return off;
	}

	/** Worth offering (x, z) to the worker: not off, in range, not answered or queued already, room in the queue. */
	public boolean wants(int x, int z) {
		if (off || !inRange(x, z) || queued.size() >= LIMIT) return false;
		long k = key(x, z);
		return !queued.contains(k) && !ready.containsKey(k);
	}

	/** The worker took (x, z). */
	public void offered(int x, int z) {
		queued.add(key(x, z));
		offered++;
	}

	/** The worker's answer for (x, z); NaN = failed. */
	public void ready(int x, int z, double h) {
		if (!inRange(x, z)) return;
		long k = key(x, z);
		queued.remove(k);
		if (off) return;
		if (Double.isNaN(h) || h != Math.rint(h) || h <= ABSENT || h > Integer.MAX_VALUE) {
			failed++;
			return;
		}
		if (ready.size() >= LIMIT && !ready.containsKey(k)) {
			Iterator<Long> it = ready.keySet().iterator();
			it.next();
			it.remove();
			evicted++;
		}
		ready.put(k, (int) h);
		answered++;
	}

	/**
	 * The generator surface at (x, z): the worker's answer when there is one (checked against {@code live} while in its self-check
	 * share), else {@code live.applyAsInt(x, z)}. Either way the value the live generator gives.
	 */
	public int answer(int x, int z, IntBinaryOperator live) {
		Integer w = off || !inRange(x, z) ? null : ready.remove(key(x, z));
		if (w == null) return live.applyAsInt(x, z);
		long n = ++served;
		if (n > SELF_CHECK && n % CHECK_EVERY != 0) return w;
		checks++;
		int s = live.applyAsInt(x, z);
		if (s != w) {
			mismatches++;
			off = true;
			ready.clear();
			queued.clear();
			lastMismatch = new int[]{x, z, w, s};
		}
		return s;
	}

	/** {x, z, worker, live} of the difference that turned this world's prefetch off, or null. */
	public int[] lastMismatch;

	public int readySize() {
		return ready.size();
	}

	public int queuedSize() {
		return queued.size();
	}
}
