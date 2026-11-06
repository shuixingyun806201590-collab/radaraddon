package com.yourname.radaraddon.ai.ship;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

/**
 * The generator half of ShipDepth for one world (PERF2-T, card docs/ai/tasks/2026-10-30-perf2-terrain-taov-spawn.md). Same answers and
 * the same per-tick allowance as the old ShipDepth: a known cell answers from memory; an unknown one costs one probe of the shared
 * ShipDepthTally, and over the allowance it answers NaN. What changed is where the probe's work happens and what is kept:
 * <ul>
 * <li>cells live in 16 x 16 regions (one chart block each, float arrays) with least recently used eviction of EVICT regions at a time
 * past regionMax, instead of a boxed map cleared whole at 100 000 cells (spark 10-30: four ships planning 8 km need ~158 000 cells, the
 * clear threw the chart's retry pass back onto the generator);</li>
 * <li>a cell asked over the allowance is also offered to the worker (ShipDepthGen.offer); a worker answer waiting for a cell is taken as
 * that cell's probe (it still costs one of the tick's allowance, so cells become known exactly when they did before), and the first
 * SELF_CHECK of them are checked against the server thread's own probe; one disagreement drops every worker answer and the worker.</li>
 * </ul>
 * No Minecraft types (offline tests run it as is). Server thread. Top-level class.
 */
public final class ShipDepthBook {
	public static final int CELL = 8, SELF_CHECK = 64, EVICT = 64;
	final int regionMax;
	private final HashMap<Long, ShipDepthRegion> regions = new HashMap<>();
	private ShipDepthRegion last;
	private long clock;
	private boolean asyncOff;
	private int checks;
	public long hits, probes, syncProbes, workerProbes, deferred, offered, evicted, mismatches;

	public ShipDepthBook(int regionMax) {
		this.regionMax = Math.max(EVICT + 1, regionMax);
	}

	static long key(int rx, int rz) {
		return ((long) rx << 32) ^ (rz & 0xffffffffL);
	}

	private ShipDepthRegion region(int cx, int cz, boolean create) {
		int rx = cx >> 4, rz = cz >> 4;
		long k = key(rx, rz);
		ShipDepthRegion r = last;
		if (r == null || r.key != k) {
			r = regions.get(k);
			if (r == null) {
				if (!create) return null;
				if (regions.size() >= regionMax) evict();
				r = new ShipDepthRegion(k);
				regions.put(k, r);
			}
			last = r;
		}
		r.used = ++clock;
		return r;
	}

	/** Drops the EVICT least recently used regions. */
	private void evict() {
		ArrayList<ShipDepthRegion> all = new ArrayList<>(regions.values());
		long[] uses = new long[all.size()];
		for (int i = 0; i < uses.length; i++) uses[i] = all.get(i).used;
		Arrays.sort(uses);
		long cut = uses[Math.min(uses.length, EVICT) - 1];
		int dropped = 0;
		for (ShipDepthRegion r : all) {
			if (dropped >= EVICT || r.used > cut) continue;
			regions.remove(r.key);
			dropped++;
		}
		evicted += dropped;
		last = null;
	}

	private static int index(int cx, int cz) {
		return ((cx & 15) << 4) | (cz & 15);
	}

	/** The generator floor of the cell of block column (x, z), NaN when unknown and over this tick's allowance. */
	public double floorY(int x, int z, long now, ShipDepthTally tally, ShipDepthGen gen) {
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL), i = index(cx, cz);
		ShipDepthRegion r = region(cx, cz, false);
		if (r != null && !Float.isNaN(r.known[i])) {
			hits++;
			return r.known[i];
		}
		int px = cx * CELL + CELL / 2, pz = cz * CELL + CELL / 2;
		if (!tally.take(now)) {
			deferred++;
			if (!asyncOff) {
				if (r == null) r = region(cx, cz, true);
				if (!r.isQueued(i) && (r.ready == null || Float.isNaN(r.ready[i])) && gen.offer(px, pz)) {
					r.setQueued(i, true);
					offered++;
				}
			}
			return Double.NaN;
		}
		if (r == null) r = region(cx, cz, true);
		probes++;
		gen.charge();
		double h = Double.NaN;
		if (r.ready != null && !Float.isNaN(r.ready[i])) {
			double w = r.ready[i];
			r.ready[i] = Float.NaN;
			if (checks < SELF_CHECK) {
				checks++;
				long t0 = System.nanoTime();
				double s = gen.probe(px, pz);
				tally.spend(now, System.nanoTime() - t0);
				syncProbes++;
				if (Double.compare(s, w) != 0) {
					mismatches++;
					gen.mismatch(px, pz, w, s);
					dropWorker();
				}
				h = s;
			} else {
				h = w;
				workerProbes++;
			}
		}
		if (Double.isNaN(h)) {
			long t0 = System.nanoTime();
			h = gen.probe(px, pz);
			tally.spend(now, System.nanoTime() - t0);
			syncProbes++;
		}
		r.known[i] = (float) h;
		return h;
	}

	/** A worker answer for block column (x, z) (a cell centre it was offered); ignored once the worker is dropped. NaN = failed. */
	public void ready(int x, int z, double h) {
		int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL), i = index(cx, cz);
		ShipDepthRegion r = regions.get(key(cx >> 4, cz >> 4));
		if (r == null) return; // evicted meanwhile: asked again later
		r.setQueued(i, false);
		if (asyncOff || Double.isNaN(h) || !Float.isNaN(r.known[i])) return;
		if (r.ready == null) {
			r.ready = new float[ShipDepthRegion.SIZE];
			Arrays.fill(r.ready, Float.NaN);
		}
		r.ready[i] = (float) h;
	}

	/** Worker answers are no longer trusted (or the worker stopped): forget them and never offer again. */
	public void dropWorker() {
		asyncOff = true;
		for (ShipDepthRegion r : regions.values()) {
			r.ready = null;
			Arrays.fill(r.queued, 0L);
		}
	}

	public boolean workerOff() {
		return asyncOff;
	}

	public int regions() {
		return regions.size();
	}

	public void clear() {
		regions.clear();
		last = null;
	}
}
