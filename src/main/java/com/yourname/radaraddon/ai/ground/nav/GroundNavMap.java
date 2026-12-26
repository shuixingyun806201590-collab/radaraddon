package com.yourname.radaraddon.ai.ground.nav;

/**
 * The navigation map of one world for one vehicle class (the rules decide what is blocked): a bounded cache of {@link GroundNavChunk}s
 * built lazily under the shared {@link GroundNavBudget}, with incremental invalidation and the stuck-penalty overlay.
 * <p>Building is layered (see the chunk): {@link #ensureRaw} samples columns, {@link #ensureDerived} needs the raw layer of the 3 x 3
 * neighbourhood and computes gradient / blocked / clearance over a 36 x 36 window (one build unit), {@link #ensureGraph} needs the derived
 * layer of the chunk and its four side neighbours and computes entrances and intra-chunk costs (one build unit). Each returns false when
 * the budget ran out or something is still pending; the caller tries again next tick (the searches are written to pause on it).
 * <p>Invalidation: a chunk is resampled when {@link GroundTerrain#version} differs from the version it was sampled at (checked at most
 * once a second per chunk, on use), when {@link #refreshNear} finds it older than {@code refreshTicks} around a vehicle (so craters the
 * game never reports still show up within seconds), or when {@link #invalidate} is called by a block-change hook. A resample that changed
 * any column dirties the derived layer of the 3 x 3 neighbourhood and the graphs of those chunks' side neighbours, nothing else.
 * <p>Penalties: up to {@link #MAX_PENALTIES} discs (centre, radius, cost per metre at the centre falling linearly to the rim, expiry
 * tick) or walls (a segment across the stuck heading, flat cost inside its thickness); the searches add the sum at a cell to the edge
 * cost. Chunks remember the latest expiry of any penalty that touches them so the common case costs one compare.
 * <p>Memory: {@code maxChunks} (default 3000, about 7 MB); above it the least recently used chunk is evicted. Searches never keep chunk
 * references across ticks, they look chunks up by key.
 */
public final class GroundNavMap {
	static final int MAX_PENALTIES = 48;
	/** Build units (about 50 µs each): a derived layer, an entrance scan, one intra-chunk Dijkstra row. */
	static final int DERIVED_UNITS = 2, GRAPH_UNITS = 1, ROW_UNITS = 3;
	public final GroundTerrain terrain;
	public final GroundNavRules rules;
	public int maxChunks = 3000;
	/** Exact intra-chunk costs (one Dijkstra per expanded entrance) instead of the component + Euclidean estimate. */
	public boolean exactIntra;
	/** Ticks between near-field resamples (5 s) and between unknown-chunk retries (2 s). */
	public int refreshTicks = 100, unknownRetryTicks = 40, versionCheckTicks = 20;
	public long chunksBuilt, derivedBuilt, graphsBuilt, rowsBuilt, evictions, rawChanges, derivedNanos, graphNanos, rowNanos, graphEntrances;
	private long[] keys = new long[1024];
	private GroundNavChunk[] vals = new GroundNavChunk[1024];
	private int count, mask = 1023;
	private long useClock;
	/** Current tick (set by the pilots each tick): eviction never takes a chunk used this tick or the last, so a working set larger than
	 * the cap degrades to a soft cap instead of thrashing. */
	private long tick;

	public void setTick(long t) {
		tick = t;
	}

	/** The tick the pilots last set (penalty lifetimes are counted from it). */
	public long tick() {
		return tick;
	}
	// derived-layer working buffers: chunk + 10 halo, or 16 for oversized hulls
	private final int W, HALO, DT_HALO, DW;
    private final float[] wh;
    private final boolean[] wvalid, wblocked;
    private final byte[] wcls;
    private final int[] wdist;
    // One raw lookup per footprint sample. No chunk requests and no stale partial rows.
    double supportAt(double x, double z) {
        int bx=GroundNavMath.floor(x), bz=GroundNavMath.floor(z);
        GroundNavChunk c=peek(bx >> 4,bz >> 4);
        if(c==null || !c.rawDone)return Double.NaN;
        int i=GroundNavChunk.index(bx & 15,bz & 15);
        if(rules.hardBlocked(c.cls[i],c.depth[i]*.25))return Double.NaN;
        return c.h[i];
    }

    private final double[] dj = new double[256];
	private final GroundNavHeap djHeap = new GroundNavHeap(512);
	private final boolean[] djClosed = new boolean[256];
	private int[] entTmpCell = new int[64], entTmpSide = new int[64];
	// penalties
	private int penaltyCount;
	private final double[] penX = new double[MAX_PENALTIES], penZ = new double[MAX_PENALTIES], penR = new double[MAX_PENALTIES],
			penCost = new double[MAX_PENALTIES], penAx = new double[MAX_PENALTIES], penAz = new double[MAX_PENALTIES], penThick = new double[MAX_PENALTIES];
	/** Half thickness (m) of a {@link #penalizeWall} segment: a base plus a share of its half length (the inferred line's angle is uncertain). */
	public double wallHalfThickness = 3.5, wallThicknessPerLength = 0.1, wallMaxHalfThickness = 8.0;
	private final long[] penUntil = new long[MAX_PENALTIES];
	/**
	 * GV-18: the team a danger disc belongs to (0 = every vehicle: stuck walls, one-side maps). The red and blue test tanks share one map:
	 * red's disc round the blue hull lay under blue's own tracks — every move dearer than standing, both sides froze for 20 s (bench
	 * mir_open, user 11-04 "对峙时间太久了 两边就纯蹲坑"). {@link #viewTeam} is the team of the pilot planning now: the others' discs are not
	 * charged.
	 */
	private final int[] penTeam = new int[MAX_PENALTIES];
	public int viewTeam;
	private GroundNavChunk last;

	public GroundNavMap(GroundTerrain terrain, GroundNavRules rules) {
		this.terrain = terrain;
		this.rules = rules;
        // The 8 m distance-transform radius saturates before a giant's half-width.
        // Still contained in the same 3x3 raw chunks. Keep the old small maps unchanged.
        DT_HALO = rules.clearNeed > 8 ? 12 : 8;
        HALO = DT_HALO == 12 ? 16 : 10;
        W = 16 + 2 * HALO;
        DW = 16 + 2 * DT_HALO;
        wh = new float[W * W];
        wvalid = new boolean[W * W];
        wblocked = new boolean[W * W];
        wcls = new byte[W * W];
        wdist = new int[DW * DW];
	}

	// ---------------------------------------------------------------- chunk store

	private static int hash(long k) {
		k ^= k >>> 33;
		k *= 0xff51afd7ed558ccdL;
		k ^= k >>> 33;
		return (int) k;
	}

	/** The chunk, or null when not cached. */
	GroundNavChunk peek(int cx, int cz) {
		GroundNavChunk l = last;
		if (l != null && l.cx == cx && l.cz == cz) {
			l.lastUseTick = tick;
			return l;
		}
		long key = GroundNavMath.chunkKey(cx, cz);
		int i = hash(key) & mask;
		while (vals[i] != null) {
			if (keys[i] == key) {
				last = vals[i];
				last.lastUseTick = tick;
				return last;
			}
			i = (i + 1) & mask;
		}
		return null;
	}

	/** The chunk, created (empty) when absent; marks it used. */
	GroundNavChunk chunk(int cx, int cz) {
		GroundNavChunk c = peek(cx, cz);
		if (c == null) {
			c = new GroundNavChunk(cx, cz);
			if ((count + 1) * 2 > vals.length) rehash(vals.length * 2);
			int i = hash(c.key) & mask;
			while (vals[i] != null) i = (i + 1) & mask;
			keys[i] = c.key;
			vals[i] = c;
			count++;
			chunksBuilt++;
			last = c;
			if (count > maxChunks) evict();
		}
		c.lastUse = ++useClock;
		c.lastUseTick = tick;
		return c;
	}

	private void rehash(int n) {
		long[] ok = keys;
		GroundNavChunk[] ov = vals;
		keys = new long[n];
		vals = new GroundNavChunk[n];
		mask = n - 1;
		for (int j = 0; j < ov.length; j++) {
			if (ov[j] == null) continue;
			int i = hash(ok[j]) & mask;
			while (vals[i] != null) i = (i + 1) & mask;
			keys[i] = ok[j];
			vals[i] = ov[j];
		}
	}

	private void evict() {
		int victim = -1;
		long oldest = Long.MAX_VALUE;
		for (int i = 0; i < vals.length; i++) {
			GroundNavChunk c = vals[i];
			if (c != null && c.lastUse < oldest && c.lastUseTick + 1 < tick) {
				oldest = c.lastUse;
				victim = i;
			}
		}
		if (victim < 0) return;
		if (vals[victim] == last) last = null;
		if (vals[victim].crushCells > 0) crushChunks--;
		vals[victim] = null;
		count--;
		evictions++;
		// re-insert the cluster after the hole (open addressing)
		int i = (victim + 1) & mask;
		while (vals[i] != null) {
			GroundNavChunk c = vals[i];
			long k = keys[i];
			vals[i] = null;
			int j = hash(k) & mask;
			while (vals[j] != null) j = (j + 1) & mask;
			keys[j] = k;
			vals[j] = c;
			i = (i + 1) & mask;
		}
	}

	public int chunkCount() {
		return count;
	}

	/** Approximate bytes held by the cached chunks. */
	public long bytes() {
		long b = keys.length * 12L + wh.length * 4L + wvalid.length * 2L + wdist.length * 4L;
		for (int i = 0; i < vals.length; i++) if (vals[i] != null) b += vals[i].bytes();
		return b;
	}

	/** Drops every chunk (world unload). */
	public void clear() {
		java.util.Arrays.fill(vals, null);
		count = 0;
		crushChunks = 0;
		last = null;
		penaltyCount = 0;
	}

	// ---------------------------------------------------------------- raw layer

	/** Samples the chunk's columns under the budget; true when its raw layer is complete and current. */
	boolean ensureRaw(GroundNavChunk c, GroundNavBudget budget) {
		long now = budget.tick;
		if (c.rawDone && c.versionTick + versionCheckTicks <= now) {
			c.versionTick = now;
			int v = terrain.version(c.cx, c.cz);
			if (v != c.rawVersion) {
				c.rawDone = false;
				c.rawCursor = 0;
			} else if (c.allUnknown && c.rawTick + unknownRetryTicks <= now) {
				c.rawDone = false;
				c.rawCursor = 0;
			}
		}
		if (c.rawDone) return true;
		if (c.rawCursor == 0) c.rawVersion = terrain.version(c.cx, c.cz);
		boolean changed = c.rawTick < 0;
		boolean first = c.rawTick < 0;
		int x0 = c.cx << 4, z0 = c.cz << 4;
		while (c.rawCursor < GroundNavChunk.CELLS) {
			if (!budget.terrainLeft()) return false;
			int i = c.rawCursor;
			int x = x0 + (i & 15), z = z0 + (i >> 4);
			budget.terrain();
			float hh = (float) terrain.height(x, z);
			int cl = terrain.cellClass(x, z);
			if (Float.isNaN(hh)) cl = GroundCell.UNKNOWN;
			if (cl < 0 || cl >= GroundCell.COUNT) cl = GroundCell.SOLID;
			int d = 0;
			if (cl == GroundCell.WATER || cl == GroundCell.CRUSH) {
				// water: depth in quarter blocks; GV-13 crushable column: the approach speed it needs, in quarter m/s
				double wd = terrain.waterDepth(x, z);
				d = (int) Math.ceil(wd * 4.0 - 1.0e-9);
				if (d < 0) d = 0;
				if (d > 63) d = 63;
			}
			if (!first) {
				float oh = c.h[i];
				if (c.cls[i] != cl || c.depth[i] != d || !(oh == hh || (Float.isNaN(oh) && Float.isNaN(hh)))) changed = true;
			}
			if (first ? cl == GroundCell.CRUSH : (c.cls[i] == GroundCell.CRUSH) != (cl == GroundCell.CRUSH)) {
				boolean had = c.crushCells > 0;
				c.crushCells += cl == GroundCell.CRUSH ? 1 : -1;
				if (had != c.crushCells > 0) crushChunks += had ? -1 : 1;
			}
			c.h[i] = hh;
			c.cls[i] = (byte) cl;
			c.depth[i] = (byte) d;
			c.rawCursor++;
		}
		c.rawDone = true;
		c.rawTick = now;
		c.versionTick = now;
		boolean unknown = true;
		for (int i = 0; i < GroundNavChunk.CELLS && unknown; i++) if (c.cls[i] != GroundCell.UNKNOWN) unknown = false;
		c.allUnknown = unknown;
		if (changed) {
			c.rawSerial++;
			if (!first) rawChanges++;
			for (int dz = -1; dz <= 1; dz++) {
				for (int dx = -1; dx <= 1; dx++) {
					GroundNavChunk n = dx == 0 && dz == 0 ? c : peek(c.cx + dx, c.cz + dz);
					if (n != null) dirtyDerived(n);
				}
			}
		}
		return true;
	}

	private void dirtyDerived(GroundNavChunk n) {
		n.derivedDirty = true;
		n.graphDirty = true;
		for (int s = 0; s < 4; s++) {
			GroundNavChunk m = peek(n.cx + SX[s], n.cz + SZ[s]);
			if (m != null) m.graphDirty = true;
		}
	}

	static final int[] SX = { 1, -1, 0, 0 }, SZ = { 0, 0, 1, -1 };

	/**
	 * Version check of the chunk holding world (x, z): when the terrain's version moved since it was sampled, it is resampled under the
	 * budget (the pilot calls this along the route ahead so a change far from the hull still reaches the follower's blocked-ahead check).
	 */
	public void checkVersionAt(double x, double z, GroundNavBudget budget) {
		GroundNavChunk c = peek(GroundNavMath.floor(x) >> 4, GroundNavMath.floor(z) >> 4);
		if (c == null) return;
		if (c.rawDone && c.versionTick + versionCheckTicks > budget.tick) return;
		ensureRaw(c, budget);
	}

	/** Block-change hook: the chunk holding column (x, z) is resampled on next use. */
	public void invalidate(int x, int z) {
		GroundNavChunk c = peek(x >> 4, z >> 4);
		if (c == null) return;
		c.rawDone = false;
		c.rawCursor = 0;
	}

	/**
	 * Near-field refresh around a vehicle: chunks within {@code radiusChunks} (Chebyshev) whose raw layer is older than
	 * {@code refreshTicks} are resampled, at most one started per call so the cost spreads over ticks.
	 */
	public void refreshNear(double x, double z, int radiusChunks, GroundNavBudget budget) {
		int cx = GroundNavMath.floor(x) >> 4, cz = GroundNavMath.floor(z) >> 4;
		long now = budget.tick;
		for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
			for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
				GroundNavChunk c = peek(cx + dx, cz + dz);
				if (c == null) continue;
				if (!c.rawDone) {
					ensureRaw(c, budget);
					return;
				}
				if (c.rawTick + refreshTicks <= now) {
					c.rawDone = false;
					c.rawCursor = 0;
					ensureRaw(c, budget);
					return;
				}
			}
		}
	}

	// ---------------------------------------------------------------- derived layer

	/** True when the chunk's derived layer (gradient, clearance) is built and current; builds it under the budget otherwise. */
	boolean ensureDerived(GroundNavChunk c, GroundNavBudget budget) {
		if (c.derivedDone && !c.derivedDirty) return true;
		boolean ready = true;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				GroundNavChunk n = dx == 0 && dz == 0 ? c : chunk(c.cx + dx, c.cz + dz);
				if (!ensureRaw(n, budget)) ready = false;
			}
		}
		if (!ready) return false;
		if (!budget.buildLeft() || !budget.timeLeft()) return false;
		budget.build(DERIVED_UNITS);
		long t0 = System.nanoTime();
		buildDerived(c);
		derivedNanos += System.nanoTime() - t0;
		return true;
	}

	private void buildDerived(GroundNavChunk c) {
		// 1. gather the 36 x 36 height window from the 3 x 3 raw chunks
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				GroundNavChunk n = peek(c.cx + dx, c.cz + dz);
				int ox = dx * 16 + HALO, oz = dz * 16 + HALO;
				for (int lz = 0; lz < 16; lz++) {
					int wz = oz + lz;
					if (wz < 0 || wz >= W) continue;
					for (int lx = 0; lx < 16; lx++) {
						int wx = ox + lx;
						if (wx < 0 || wx >= W) continue;
						int i = n == null ? -1 : GroundNavChunk.index(lx, lz);
						int wi = wz * W + wx;
						if (i < 0) {
							wh[wi] = Float.NaN;
							wvalid[wi] = false;
							wblocked[wi] = true;
							wcls[wi] = 0;
						} else {
							float hh = n.h[i];
							int cl = n.cls[i];
							boolean hard = (Float.isNaN(hh) && rules.unknownBlocked) || rules.hardBlocked(cl, n.depth[i] * 0.25);
							wh[wi] = hh;
							wvalid[wi] = !hard && !Float.isNaN(hh);
							wblocked[wi] = hard;
							wcls[wi] = (byte) cl;
						}
					}
				}
			}
		}
		// 2. gradient, cliff, steepness for the 32 x 32 clearance window (chunk + 8 halo); store gradient for the chunk's own cells
		double tanClimb = rules.tanClimb, maxStep = rules.maxStep + 0.05;
		for (int wz = HALO - DT_HALO; wz < HALO + 16 + DT_HALO; wz++) {
			for (int wx = HALO - DT_HALO; wx < HALO + 16 + DT_HALO; wx++) {
				int wi = wz * W + wx;
				if (wblocked[wi]) continue;
				float h0 = wh[wi];
				// GV-20: a cell at the top of a drop is blocked (the hull would go over the edge); the cell at the foot of a wall is not — the
				// wall's own top cell is, and the clearance keeps the hull off it, as with a hard wall (the old two-sided rule blocked the foot
				// too: an RD-3 tunnel's 9-wide bore left the T-72 a broken one-cell band and no way through)
				boolean cliff = false;
				for (int s = 0; s < 4 && !cliff; s++) {
					int ni = (wz + SZ[s]) * W + wx + SX[s];
					if (wvalid[ni] && h0 - wh[ni] > maxStep) cliff = true;
				}
				double gx = gradient(wx, wz, 1, 0), gz = gradient(wx, wz, 0, 1);
				if (cliff || gx * gx + gz * gz > tanClimb * tanClimb) wblocked[wi] = true;
				int lx = wx - HALO, lz = wz - HALO;
				if (lx >= 0 && lx < 16 && lz >= 0 && lz < 16) {
					int i = GroundNavChunk.index(lx, lz);
					c.gradX[i] = (byte) GroundNavMath.clamp(Math.round(gx * 64.0), -127, 127);
					c.gradZ[i] = (byte) GroundNavMath.clamp(Math.round(gz * 64.0), -127, 127);
					int f = 0;
					if (c.cls[i] == GroundCell.ROAD) {
						for (int s = 0; s < 4; s++) {
							int ni = (wz + SZ[s]) * W + wx + SX[s];
							if (wvalid[ni] && wcls[ni] != GroundCell.ROAD) f |= 1;
						}
					}
					c.flags[i] = (byte) f;
				}
			}
		}
		computeClearance(c);
		c.derivedDone = true;
		c.derivedDirty = false;
		c.derivedSerial++;
		c.graphDirty = true;
		for (int s = 0; s < 4; s++) {
			GroundNavChunk m = peek(c.cx + SX[s], c.cz + SZ[s]);
			if (m != null) m.graphDirty = true;
		}
		derivedBuilt++;
	}

	private void computeClearance(GroundNavChunk c) {
		// 3. chamfer 3-4 distance transform over the 32 x 32 window; cells beyond the window are irrelevant (cap = 8 cells = 24 units)
		int cap = DT_HALO * 3;
		boolean obstacle = false;
		for (int z = 0; z < DW; z++) {
			for (int x = 0; x < DW; x++) {
				int wi = (z + HALO - DT_HALO) * W + x + HALO - DT_HALO;
				obstacle |= wblocked[wi];
				wdist[z * DW + x] = wblocked[wi] ? 0 : cap;
			}
		}
		// An unobstructed window (including the entire halo) has constant capped clearance.
		if (!obstacle) {
			java.util.Arrays.fill(c.clear8, (byte) (DT_HALO * 8));
			return;
		}
		for (int z = 0; z < DW; z++) {
			for (int x = 0; x < DW; x++) {
				int i = z * DW + x, d = wdist[i];
				if (d == 0) continue;
				if (x > 0) d = Math.min(d, wdist[i - 1] + 3);
				if (z > 0) {
					d = Math.min(d, wdist[i - DW] + 3);
					if (x > 0) d = Math.min(d, wdist[i - DW - 1] + 4);
					if (x + 1 < DW) d = Math.min(d, wdist[i - DW + 1] + 4);
				}
				wdist[i] = d;
			}
		}
		for (int z = DW - 1; z >= 0; z--) {
			for (int x = DW - 1; x >= 0; x--) {
				int i = z * DW + x, d = wdist[i];
				if (d == 0) continue;
				if (x + 1 < DW) d = Math.min(d, wdist[i + 1] + 3);
				if (z + 1 < DW) {
					d = Math.min(d, wdist[i + DW] + 3);
					if (x + 1 < DW) d = Math.min(d, wdist[i + DW + 1] + 4);
					if (x > 0) d = Math.min(d, wdist[i + DW - 1] + 4);
				}
				wdist[i] = d;
			}
		}
		for (int lz = 0; lz < 16; lz++) {
			for (int lx = 0; lx < 16; lx++) {
				int d = wdist[(lz + DT_HALO) * DW + lx + DT_HALO];
				int e = (d * 8 + 1) / 3;
				if (e > DT_HALO * 8) e = DT_HALO * 8;
				c.clear8[GroundNavChunk.index(lx, lz)] = (byte) e;
			}
		}
	}

	/** Windowed central-difference gradient along one window axis (stride 1 or W) using valid neighbours only; 0 when none. */
	/**
	 * Grade of window cell (wx, wz) along (sx, sz): least squares over ±{@code rules.gradSpan} cells anchored at the cell itself (each valid
	 * sample k cells away adds k·(h − h0) / k²), samples past a step over {@code maxStep} left out (another surface). GV-11 (user 11-02: MC
	 * ground rises in whole blocks and path mods stall on the 1 m steps): the GV-2 central difference over ±2 cells read a 21° staircase up
	 * to 27° (0.5, over the T-72's 0.45 planning limit: cells blocked, the local sampler waited on the stairs 60 s, bench
	 * tac_highground_blocky first shot 79 s); over ±3 cells (6 m, most of the hull — the grade the hull stands on) it reads ≤ 0.43 (13.7 s).
	 * ±4 smeared real slope edges (GV-2 bench: eight_vehicles stalls, cliff_terrace missed); "±3 only where ±2 is over the limit" left a
	 * patchwork the GV-2 referee stalled on 548 times. Steps themselves are limited by the neighbour check.
	 */
	private double gradient(int wx, int wz, int sx, int sz) {
		int w0 = wz * W + wx;
		double h0 = wh[w0], num = 0.0, den = 0.0;
		if (!wvalid[w0]) {
			// no height here (unknown, not blocked): symmetric pairs only
			for (int k = 1; k <= rules.gradSpan; k++) {
				int ax = wx + k * sx, az = wz + k * sz, bx = wx - k * sx, bz = wz - k * sz;
				if (ax >= W || az >= W || bx < 0 || bz < 0) continue;
				int a = az * W + ax, b = bz * W + bx;
				if (!wvalid[a] || !wvalid[b]) continue;
				num += k * (wh[a] - wh[b]);
				den += 2.0 * k * k;
			}
			return den == 0.0 ? 0.0 : num / den;
		}
		double maxStep = rules.maxStep + 0.05;
		// Both callers use a cardinal axis. Bound the span once per side and walk the flat array.
		int coord = sx == 1 ? wx : wz;
		int stride = sx + sz * W;
		for (int side = -1; side <= 1; side += 2) {
			double prev = h0;
			int end = Math.min(rules.gradSpan, side < 0 ? coord : W - 1 - coord);
			int step = side * stride;
			for (int k = 1, a = w0 + step; k <= end; k++, a += step) {
				// past a cliff (or a hole in the data) the ground is another surface: it must not tilt this one
				if (!wvalid[a] || Math.abs(wh[a] - prev) > maxStep) break;
				prev = wh[a];
				num += side * k * (wh[a] - h0);
				den += (double) k * k;
			}
		}
		return den == 0.0 ? 0.0 : num / den;
	}

	// ---------------------------------------------------------------- graph layer

	/** True when the entrance graph of the chunk is built and current; builds it under the budget otherwise. */
	boolean ensureGraph(GroundNavChunk c, GroundNavBudget budget) {
		if (c.graphDone && !c.graphDirty) return true;
		boolean ready = ensureDerived(c, budget);
		for (int s = 0; s < 4; s++) {
			GroundNavChunk n = chunk(c.cx + SX[s], c.cz + SZ[s]);
			if (!ensureDerived(n, budget)) ready = false;
		}
		if (!ready) return false;
		if (!budget.buildLeft() || !budget.timeLeft()) return false;
		long t0 = System.nanoTime();
		int n = buildGraph(c);
		graphNanos += System.nanoTime() - t0;
		graphEntrances += n;
		budget.build(GRAPH_UNITS);
		return true;
	}

	/**
	 * Connected components of the chunk's passable cells (8-connected by clearance, slope direction ignored) and the mean cost factor
	 * (class x (1 + half the uphill cost at the cell's gradient)); fills entComp and the Euclidean intra estimates.
	 */
	private void components(GroundNavChunk c) {
		int need = rules.clearNeed8;
		java.util.Arrays.fill(compOf, -1);
		int comps = 0;
		double sum = 0.0;
		int cnt = 0;
		for (int seed = 0; seed < 256; seed++) {
			if ((c.clear8[seed] & 0xff) < need || compOf[seed] >= 0) continue;
			int head = 0, tail = 0;
			compStack[tail++] = seed;
			compOf[seed] = comps;
			while (head < tail) {
				int u = compStack[head++];
				double g = GroundNavMath.hypot(c.gradX[u] / 64.0, c.gradZ[u] / 64.0) / rules.tanClimb;
				sum += rules.classCost[c.cls[u]] * (1.0 + 0.5 * rules.uphillCost * g * g);
				cnt++;
				int ux = u & 15, uz = u >> 4;
				for (int d = 0; d < 8; d++) {
					int vx = ux + DX[d], vz = uz + DZ[d];
					if (vx < 0 || vx > 15 || vz < 0 || vz > 15) continue;
					int v = GroundNavChunk.index(vx, vz);
					if (compOf[v] >= 0 || (c.clear8[v] & 0xff) < need) continue;
					compOf[v] = comps;
					compStack[tail++] = v;
				}
			}
			comps++;
		}
		c.meanCost = (float) (cnt == 0 ? 1.0 : sum / cnt);
		int n = c.entCount;
		for (int i = 0; i < n; i++) c.entComp[i] = compOf[c.entCell[i]];
		for (int i = 0; i < n; i++) {
			int ci = c.entCell[i];
			for (int j = 0; j < n; j++) {
				int cj = c.entCell[j];
				c.intra[i * n + j] = c.entComp[i] == c.entComp[j] ? (float) lineEstimate(c, ci, cj) : Float.POSITIVE_INFINITY;
			}
		}
	}

	/**
	 * Intra-chunk cost estimate between two cells of one component: the directed edge cost sampled every cell along the straight line
	 * (so roads, soft ground and slope direction along the line count), or, when the line crosses a blocked cell, the Euclidean distance x
	 * the chunk's mean cost x 1.3 (an unknown detour).
	 */
	private double lineEstimate(GroundNavChunk c, int a, int b) {
		int ax = a & 15, az = a >> 4, bx = b & 15, bz = b >> 4;
		double dx = bx - ax, dz = bz - az, len = GroundNavMath.hypot(dx, dz);
		if (len < 1.0e-9) return 0.0;
		double ux = dx / len, uz = dz / len;
		int k = (int) Math.ceil(len);
		double step = len / k, sum = 0.0;
		int need = rules.clearNeed8;
		for (int s = 1; s <= k; s++) {
			double t = (double) s / k;
			int x = (int) Math.round(ax + dx * t), z = (int) Math.round(az + dz * t);
			if (x < 0) x = 0;
			if (x > 15) x = 15;
			if (z < 0) z = 0;
			if (z > 15) z = 15;
			int i = GroundNavChunk.index(x, z);
			if ((c.clear8[i] & 0xff) < need) return len * c.meanCost * 1.3;
			double e = rules.edgeCost(step, ux, uz, c.gradX[i] / 64.0, c.gradZ[i] / 64.0, c.cls[i], (c.clear8[i] & 0xff) / 8.0, 0.0);
			if (e == Double.POSITIVE_INFINITY) return len * c.meanCost * 1.3;
			if ((c.flags[i] & 1) != 0) e *= rules.roadEdgeCost;
			sum += e;
		}
		return sum;
	}

	private final int[] compOf = new int[256], compStack = new int[256];

	/**
	 * True when row i of the chunk's intra-chunk cost matrix is usable: always with the Euclidean estimate; with {@link #exactIntra} it runs
	 * the Dijkstra (ROW_UNITS build units) the first time.
	 */
	boolean ensureIntraRow(GroundNavChunk c, int i, GroundNavBudget budget) {
		if (!exactIntra || c.rowDone[i]) return true;
		if (!budget.buildLeft() || !budget.timeLeft()) return false;
		long t0 = System.nanoTime();
		dijkstra(c, c.entCell[i], false, -1L);
		int n = c.entCount;
		for (int j = 0; j < n; j++) c.intra[i * n + j] = (float) dj[c.entCell[j]];
		c.rowDone[i] = true;
		rowsBuilt++;
		rowNanos += System.nanoTime() - t0;
		budget.build(ROW_UNITS);
		return true;
	}

	/** Builds the entrance graph; returns the entrance count (the budget units it cost). */
	private int buildGraph(GroundNavChunk c) {
		int need = rules.clearNeed8;
		int n = 0;
		for (int s = 0; s < 4; s++) {
			GroundNavChunk nb = peek(c.cx + SX[s], c.cz + SZ[s]);
			int runStart = -1, roadStart = -1;
			for (int t = 0; t <= 16; t++) {
				boolean ok = false, road = false;
				if (t < 16) {
					int lx = s == 0 ? 15 : s == 1 ? 0 : t, lz = s == 2 ? 15 : s == 3 ? 0 : t;
					int mx = s == 0 ? 0 : s == 1 ? 15 : t, mz = s == 2 ? 0 : s == 3 ? 15 : t;
					int li = GroundNavChunk.index(lx, lz);
					ok = (c.clear8[li] & 0xff) >= need && nb != null && (nb.clear8[GroundNavChunk.index(mx, mz)] & 0xff) >= need;
					road = ok && c.cls[li] == GroundCell.ROAD;
				}
				// a road crossing the border gets its own entrance at the road's midpoint, so the line estimates can follow roads
				if (road && roadStart < 0) roadStart = t;
				if (!road && roadStart >= 0) {
					n = addEntrance(n, s, roadStart + (t - roadStart) / 2);
					roadStart = -1;
				}
				if (ok && runStart < 0) runStart = t;
				if (!ok && runStart >= 0) {
					int len = t - runStart;
					int mid = runStart + len / 2;
					n = addEntrance(n, s, mid);
					// a fully open side gets the midpoint only (the corridor's fine search finds the exact crossing); a long partial run
					// also gets its ends, so a path hugging an obstacle has a node near it
					if (len >= 10 && len < 16) {
						n = addEntrance(n, s, runStart + 1);
						n = addEntrance(n, s, t - 2);
					}
					runStart = -1;
				}
			}
		}
		if (c.entCell.length != n) {
			c.entCell = new int[n];
			c.entSide = new int[n];
			c.intra = new float[n * n];
			c.rowDone = new boolean[n];
			c.entComp = new int[n];
		}
		System.arraycopy(entTmpCell, 0, c.entCell, 0, n);
		System.arraycopy(entTmpSide, 0, c.entSide, 0, n);
		c.entCount = n;
		java.util.Arrays.fill(c.rowDone, false);
		components(c);
		c.graphDone = true;
		c.graphDirty = false;
		graphsBuilt++;
		return n;
	}

	private int addEntrance(int n, int side, int t) {
		int lx = side == 0 ? 15 : side == 1 ? 0 : t, lz = side == 2 ? 15 : side == 3 ? 0 : t;
		int cell = GroundNavChunk.index(lx, lz);
		for (int i = 0; i < n; i++) if (entTmpSide[i] == side && entTmpCell[i] == cell) return n;
		if (n == entTmpCell.length) {
			entTmpCell = java.util.Arrays.copyOf(entTmpCell, n * 2);
			entTmpSide = java.util.Arrays.copyOf(entTmpSide, n * 2);
		}
		entTmpCell[n] = cell;
		entTmpSide[n] = side;
		return n + 1;
	}

	private static final int[] DX = { 1, -1, 0, 0, 1, 1, -1, -1 }, DZ = { 0, 0, 1, -1, 1, -1, 1, -1 };
	private static final double SQRT2 = Math.sqrt(2.0);

	/**
	 * Dijkstra inside one chunk from a local cell over its passable cells with the directed edge cost (reversed when {@code reverse}:
	 * costs of moving toward the source, for goal distances); results in {@link #dj} (+inf unreachable). {@code tick} < 0 ignores the
	 * penalties (for the cached intra rows), a real tick charges them (for a search's start and goal chunk distances).
	 */
	void dijkstra(GroundNavChunk c, int from, boolean reverse, long tick) {
		java.util.Arrays.fill(dj, Double.POSITIVE_INFINITY);
		java.util.Arrays.fill(djClosed, false);
		djHeap.clear();
		int need = rules.clearNeed8;
		if ((c.clear8[from] & 0xff) < need) return;
		dj[from] = 0.0;
		djHeap.push(from, 0.0, 0.0);
		while (!djHeap.isEmpty()) {
			int u = djHeap.peekNode();
			double g = djHeap.peekG();
			djHeap.pop();
			if (djClosed[u] || g > dj[u]) continue;
			djClosed[u] = true;
			int ux = u & 15, uz = u >> 4;
			for (int d = 0; d < 8; d++) {
				int vx = ux + DX[d], vz = uz + DZ[d];
				if (vx < 0 || vx > 15 || vz < 0 || vz > 15) continue;
				int v = GroundNavChunk.index(vx, vz);
				if (djClosed[v] || (c.clear8[v] & 0xff) < need) continue;
				double len = d < 4 ? 1.0 : SQRT2;
				double cost = reverse ? cellEdge(c, v, c, u, -DX[d] / len, -DZ[d] / len, len, tick) : cellEdge(c, u, c, v, DX[d] / len, DZ[d] / len, len, tick);
				if (cost == Double.POSITIVE_INFINITY) continue;
				double ng = g + cost;
				if (ng < dj[v]) {
					dj[v] = ng;
					djHeap.push(v, ng, ng);
				}
			}
		}
	}

	double djDist(int cell) {
		return dj[cell];
	}

	/** Edge cost from cell a (chunk ca, index ia) onto cell b (chunk cb, index ib) in unit direction (dx, dz) over length len. */
	double cellEdge(GroundNavChunk ca, int ia, GroundNavChunk cb, int ib, double dx, double dz, double len, long tick) {
		double dh = cb.h[ib] - ca.h[ia];
		double cost = rules.edgeCost(len, dx, dz, cb.gradX[ib] / 64.0, cb.gradZ[ib] / 64.0, cb.cls[ib], (cb.clear8[ib] & 0xff) / 8.0, dh);
		if (cost == Double.POSITIVE_INFINITY) return cost;
		if ((cb.flags[ib] & 1) != 0) cost *= rules.roadEdgeCost;
		// tick < 0 = no penalties (the cached intra-chunk graph must not bake temporary penalties in)
		if (tick >= 0 && cb.penaltyUntil >= tick && penaltyCount > 0) cost += len * penaltyAt((cb.cx << 4) + (ib & 15) + 0.5, (cb.cz << 4) + (ib >> 4) + 0.5, tick);
		return cost;
	}

	/**
	 * Cost of crossing the border from entrance cell ia of chunk ca onto its mirror cell ib of chunk cb (unit direction dx, dz): the straight
	 * move, or when that is not allowed (a cross slope), the cheaper of the two diagonal moves onto the mirror's neighbours along the
	 * border followed by the step to the mirror cell (so a slope that only allows zigzag still crosses chunk borders).
	 */
	double crossingCost(GroundNavChunk ca, int ia, GroundNavChunk cb, int ib, int dx, int dz, long tick) {
		double straight = cellEdge(ca, ia, cb, ib, dx, dz, 1.0, tick);
		if (straight < Double.POSITIVE_INFINITY) return straight;
		int bx = ib & 15, bz = ib >> 4;
		double best = Double.POSITIVE_INFINITY;
		for (int s = -1; s <= 1; s += 2) {
			int nx = bx + (dx == 0 ? s : 0), nz = bz + (dz == 0 ? s : 0);
			if (nx < 0 || nx > 15 || nz < 0 || nz > 15) continue;
			int in = GroundNavChunk.index(nx, nz);
			if ((cb.clear8[in] & 0xff) < rules.clearNeed8) continue;
			double ddx = (dx + (dx == 0 ? s : 0)) / SQRT2, ddz = (dz + (dz == 0 ? s : 0)) / SQRT2;
			double diag = cellEdge(ca, ia, cb, in, ddx, ddz, SQRT2, tick);
			if (diag == Double.POSITIVE_INFINITY) continue;
			double back = cellEdge(cb, in, cb, ib, dx == 0 ? -s : 0, dz == 0 ? -s : 0, 1.0, tick);
			if (back == Double.POSITIVE_INFINITY) continue;
			if (diag + back < best) best = diag + back;
		}
		return best;
	}

	// ---------------------------------------------------------------- point queries

	/** Clearance (eighths of a cell) at the cell holding world (x, z); -1 when the chunk's derived layer is not built. */
	public int clear8At(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.derivedDone) return -1;
		return c.clear8[GroundNavChunk.index(bx & 15, bz & 15)] & 0xff;
	}

	/**
	 * Clearance (eighths of a cell) bilinearly interpolated between the four nearest cell centres, so a hull corner's distance from a blocked
	 * cell is known below cell resolution; an unbuilt chunk counts as 0 (blocked).
	 */
	public double clearInterp(double x, double z) {
		double fx = x - 0.5, fz = z - 0.5;
		int bx = GroundNavMath.floor(fx), bz = GroundNavMath.floor(fz);
		double tx = fx - bx, tz = fz - bz;
		double c00 = clearCell(bx, bz), c10 = clearCell(bx + 1, bz), c01 = clearCell(bx, bz + 1), c11 = clearCell(bx + 1, bz + 1);
		return (c00 * (1.0 - tx) + c10 * tx) * (1.0 - tz) + (c01 * (1.0 - tx) + c11 * tx) * tz;
	}

	private double clearCell(int bx, int bz) {
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.derivedDone) return 0.0;
		return c.clear8[GroundNavChunk.index(bx & 15, bz & 15)] & 0xff;
	}

	/**
	 * Clearance of a hull corner (eighths, same convention as {@link #clearInterp}: half a cell plus the distance to the blocked face):
	 * the exact distance from the point to the nearest blocked cell's square among the 3 x 3 cells around it (an unbuilt cell counts as
	 * blocked), falling back to the interpolated field when none of them is blocked. The bilinear field alone overstates the room at a
	 * convex corner (a lone tree) by up to half a cell.
	 */
	public double cornerClear(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		double best = Double.POSITIVE_INFINITY;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				int cx = bx + dx, cz = bz + dz;
				if (clearCell(cx, cz) > 0.0) continue;
				double ex = Math.max(0.0, Math.max(cx - x, x - (cx + 1))), ez = Math.max(0.0, Math.max(cz - z, z - (cz + 1)));
				double d = ex * ex + ez * ez;
				if (d < best) best = d;
			}
		}
		if (best == Double.POSITIVE_INFINITY) return clearInterp(x, z);
		return (0.5 + Math.sqrt(best)) * 8.0;
	}

	/** Clearance in metres (chamfer distance to the nearest blocked cell centre), -1 when unknown. */
	public double clearAt(double x, double z) {
		int e = clear8At(x, z);
		return e < 0 ? -1.0 : e / 8.0;
	}

	/** Surface height at world (x, z), NaN when unknown or not sampled. */
	public double heightAt(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.rawDone) return Double.NaN;
		return c.h[GroundNavChunk.index(bx & 15, bz & 15)];
	}

	/** True when the cell at world (x, z) is a road cell on the road's edge (derived flag). */
	public boolean roadEdgeAt(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.derivedDone) return false;
		return (c.flags[GroundNavChunk.index(bx & 15, bz & 15)] & 1) != 0;
	}

	/** GV-13: chunks held with at least one CRUSH cell (0 = none anywhere: {@link #crushNear} answers without a lookup). */
	private int crushChunks;

	/** GV-13: any CRUSH cell sampled in the chunks within {@code radiusChunks} (Chebyshev) of world (x, z). */
	public boolean crushNear(double x, double z, int radiusChunks) {
		if (crushChunks <= 0) return false;
		int cx = GroundNavMath.floor(x) >> 4, cz = GroundNavMath.floor(z) >> 4;
		for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
			for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
				GroundNavChunk c = peek(cx + dx, cz + dz);
				if (c != null && c.crushCells > 0) return true;
			}
		}
		return false;
	}

	/** Cell class at world (x, z) as sampled, {@link GroundCell#UNKNOWN} when not sampled. */
	public int classAt(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.rawDone) return GroundCell.UNKNOWN;
		return c.cls[GroundNavChunk.index(bx & 15, bz & 15)];
	}

	/** Water depth (blocks) at world (x, z) as sampled, 0 when not sampled. */
	public double waterDepthAt(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.rawDone) return 0.0;
		return c.depth[GroundNavChunk.index(bx & 15, bz & 15)] * 0.25;
	}

	/** Gradient x component (tan) at the cell, 0 when unknown. */
	public double gradXAt(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.derivedDone) return 0.0;
		return c.gradX[GroundNavChunk.index(bx & 15, bz & 15)] / 64.0;
	}

	public double gradZAt(double x, double z) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.derivedDone) return 0.0;
		return c.gradZ[GroundNavChunk.index(bx & 15, bz & 15)] / 64.0;
	}

	/** True when the cell at (x, z) is drivable for the hull centre heading in (dirX, dirZ): clearance and slope direction. */
	public boolean drivable(double x, double z, double dirX, double dirZ, int need8) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		GroundNavChunk c = peek(bx >> 4, bz >> 4);
		if (c == null || !c.derivedDone) return false;
		int i = GroundNavChunk.index(bx & 15, bz & 15);
		if ((c.clear8[i] & 0xff) < need8) return false;
		return rules.slopeOk(dirX, dirZ, c.gradX[i] / 64.0, c.gradZ[i] / 64.0);
	}

	/**
	 * Straight line check from a to b for the hull centre: every cell the segment passes through (supercover walk, so a corner clip of a
	 * bad cell counts) has clearance {@code need8} and allows the direction, and consecutive cells never step more than the step limit.
	 * False when any chunk on the way is not built.
	 */
	public boolean lineClear(double ax, double az, double bx, double bz, int need8) {
		double dx = bx - ax, dz = bz - az, len = GroundNavMath.hypot(dx, dz);
		if (len < 1.0e-9) return drivable(ax, az, 0.0, 1.0, need8);
		double ux = dx / len, uz = dz / len;
		int x = GroundNavMath.floor(ax), z = GroundNavMath.floor(az);
		int xe = GroundNavMath.floor(bx), ze = GroundNavMath.floor(bz);
		int stepX = dx > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
		double tMaxX = dx == 0.0 ? Double.POSITIVE_INFINITY : ((dx > 0 ? x + 1 - ax : ax - x) / Math.abs(dx));
		double tMaxZ = dz == 0.0 ? Double.POSITIVE_INFINITY : ((dz > 0 ? z + 1 - az : az - z) / Math.abs(dz));
		double tDeltaX = dx == 0.0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(dx), tDeltaZ = dz == 0.0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(dz);
		double prevH = Double.NaN;
		for (int guard = 0; guard < 4096; guard++) {
			if (!drivable(x + 0.5, z + 0.5, ux, uz, need8)) return false;
			double h = heightAt(x + 0.5, z + 0.5);
			if (!Double.isNaN(prevH) && Math.abs(h - prevH) > rules.maxStep + 0.05) return false;
			prevH = h;
			if (x == xe && z == ze) return true;
			if (tMaxX < tMaxZ) {
				x += stepX;
				tMaxX += tDeltaX;
			} else {
				z += stepZ;
				tMaxZ += tDeltaZ;
			}
			if (tMaxX > 1.0 + 1.0e-9 && tMaxZ > 1.0 + 1.0e-9 && (x != xe || z != ze)) return true;
		}
		return false;
	}

	/**
	 * Slope-direction check of every cell the segment a-b passes through (supercover walk) for travel direction (dirX, dirZ); each
	 * cell's cross / along components are reported through the max fields so the caller can apply its escape relaxation.
	 */
	public boolean slopeAlong(double ax, double az, double bx, double bz, double dirX, double dirZ) {
		double dx = bx - ax, dz = bz - az;
		int x = GroundNavMath.floor(ax), z = GroundNavMath.floor(az);
		int xe = GroundNavMath.floor(bx), ze = GroundNavMath.floor(bz);
		int stepX = dx > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
		double tMaxX = dx == 0.0 ? Double.POSITIVE_INFINITY : ((dx > 0 ? x + 1 - ax : ax - x) / Math.abs(dx));
		double tMaxZ = dz == 0.0 ? Double.POSITIVE_INFINITY : ((dz > 0 ? z + 1 - az : az - z) / Math.abs(dz));
		double tDeltaX = dx == 0.0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(dx), tDeltaZ = dz == 0.0 ? Double.POSITIVE_INFINITY : 1.0 / Math.abs(dz);
		slopeMaxCross = 0.0;
		slopeMaxAlong = 0.0;
		for (int guard = 0; guard < 256; guard++) {
			// Both components are stored together. The supercover walk already has integer
			// cell coordinates, so neither a refloor nor a second chunk lookup is needed.
			GroundNavChunk c = peek(x >> 4, z >> 4);
			double gx = 0.0, gz = 0.0;
			if (c != null && c.derivedDone) {
				int cell = GroundNavChunk.index(x & 15, z & 15);
				gx = c.gradX[cell] / 64.0;
				gz = c.gradZ[cell] / 64.0;
			}
			double cr = GroundNavRules.cross(dirX, dirZ, gx, gz), al = Math.abs(GroundNavRules.along(dirX, dirZ, gx, gz));
			if (cr > slopeMaxCross) slopeMaxCross = cr;
			if (al > slopeMaxAlong) slopeMaxAlong = al;
			if (x == xe && z == ze) break;
			if (tMaxX < tMaxZ) {
				x += stepX;
				tMaxX += tDeltaX;
			} else {
				z += stepZ;
				tMaxZ += tDeltaZ;
			}
			if (tMaxX > 1.0 + 1.0e-9 && tMaxZ > 1.0 + 1.0e-9 && (x != xe || z != ze)) break;
		}
		return slopeMaxCross <= rules.sideLimit() && slopeMaxAlong <= rules.climbLimit();
	}

	/** Outputs of the last {@link #slopeAlong}. */
	public double slopeMaxCross, slopeMaxAlong;

	/** Minimum clearance (m) along a-b, -1 when any sample is in an unbuilt chunk. */
	public double minClearAlong(double ax, double az, double bx, double bz) {
		double dx = bx - ax, dz = bz - az, len = GroundNavMath.hypot(dx, dz);
		int n = (int) Math.ceil(len / 0.5);
		if (n < 1) n = 1;
		double m = Double.POSITIVE_INFINITY;
		for (int i = 0; i <= n; i++) {
			double t = (double) i / n;
			int e = clear8At(ax + dx * t, az + dz * t);
			if (e < 0) return -1.0;
			if (e / 8.0 < m) m = e / 8.0;
		}
		return m;
	}

	/** True when the chunk holding (x, z) has its derived layer; builds it under the budget otherwise. */
	public boolean ensureDerivedAt(double x, double z, GroundNavBudget budget) {
		int bx = GroundNavMath.floor(x), bz = GroundNavMath.floor(z);
		return ensureDerived(chunk(bx >> 4, bz >> 4), budget);
	}

	/** Builds the derived layer of every chunk within {@code radiusChunks} of (x, z) under the budget; true when all are ready. */
	public boolean ensureDerivedAround(double x, double z, int radiusChunks, GroundNavBudget budget) {
		int cx = GroundNavMath.floor(x) >> 4, cz = GroundNavMath.floor(z) >> 4;
		boolean ok = true;
		for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
			for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
				if (!ensureDerived(chunk(cx + dx, cz + dz), budget)) ok = false;
			}
		}
		return ok;
	}

	// ---------------------------------------------------------------- penalties

	/** Adds a stuck penalty disc: {@code costPerMeter} at the centre, 0 at the rim, until {@code untilTick}. */
	public void penalize(double x, double z, double radius, double costPerMeter, long untilTick) {
		penalize(x, z, radius, costPerMeter, untilTick, 0);
	}

	/** {@link #penalize} charged only to the pilots of {@code team} (0 = all). */
	public void penalize(double x, double z, double radius, double costPerMeter, long untilTick, int team) {
		int slot = newSlot();
		penTeam[slot] = team;
		penX[slot] = x;
		penZ[slot] = z;
		penR[slot] = radius;
		penAx[slot] = 0.0;
		penAz[slot] = 0.0;
		penCost[slot] = costPerMeter;
		penUntil[slot] = untilTick;
		markPenaltyBox(x - radius, z - radius, x + radius, z + radius, untilTick);
	}

	/**
	 * Adds a stuck penalty wall: a segment through (x, z) perpendicular to {@code heading}, {@code halfLength} each way,
	 * {@code wallHalfThickness} thick, costing {@code costPerMeter} inside, until {@code untilTick}. Repeated stuck events at the same
	 * obstacle grow the wall, so a hidden line obstacle (a trench the map does not show) is eventually skirted rather than probed again a
	 * few metres further along.
	 */
	public void penalizeWall(double x, double z, double heading, double halfLength, double costPerMeter, long untilTick) {
		int slot = newSlot();
		penTeam[slot] = 0;
		penX[slot] = x;
		penZ[slot] = z;
		penR[slot] = -halfLength;
		// right-hand unit vector of the heading spans the wall
		penAx[slot] = -Math.cos(heading) * halfLength;
		penAz[slot] = Math.sin(heading) * halfLength;
		penCost[slot] = costPerMeter;
		penUntil[slot] = untilTick;
		penThick[slot] = Math.min(wallMaxHalfThickness, wallHalfThickness + wallThicknessPerLength * halfLength);
		double ex = Math.abs(penAx[slot]) + penThick[slot], ez = Math.abs(penAz[slot]) + penThick[slot];
		markPenaltyBox(x - ex, z - ez, x + ex, z + ez, untilTick);
	}

	private int newSlot() {
		int slot = -1;
		long oldest = Long.MAX_VALUE;
		for (int i = 0; i < penaltyCount; i++) {
			if (penUntil[i] < oldest) {
				oldest = penUntil[i];
				slot = i;
			}
		}
		if (penaltyCount < MAX_PENALTIES) slot = penaltyCount++;
		return slot;
	}

	private void markPenaltyBox(double x0, double z0, double x1, double z1, long untilTick) {
		int cx0 = GroundNavMath.floor(x0) >> 4, cx1 = GroundNavMath.floor(x1) >> 4;
		int cz0 = GroundNavMath.floor(z0) >> 4, cz1 = GroundNavMath.floor(z1) >> 4;
		for (int cz = cz0; cz <= cz1; cz++) {
			for (int cx = cx0; cx <= cx1; cx++) {
				GroundNavChunk c = chunk(cx, cz);
				if (c.penaltyUntil < untilTick) c.penaltyUntil = untilTick;
			}
		}
	}

	/** Sum of the active penalties at a point (cost per metre): discs fall linearly to the rim, walls are flat inside their thickness. */
	public double penaltyAt(double x, double z, long tick) {
		double sum = 0.0;
		for (int i = 0; i < penaltyCount; i++) {
			if (penUntil[i] < tick || penTeam[i] != 0 && penTeam[i] != viewTeam) continue;
			if (penR[i] >= 0.0) {
				double d = GroundNavMath.hypot(x - penX[i], z - penZ[i]);
				if (d < penR[i]) sum += penCost[i] * (1.0 - d / penR[i]);
			} else {
				// distance from the point to the segment centre ± (ax, az)
				double ax = penAx[i], az = penAz[i], l2 = ax * ax + az * az;
				double px = x - penX[i], pz = z - penZ[i];
				double t = l2 < 1.0e-9 ? 0.0 : GroundNavMath.clamp((px * ax + pz * az) / l2, -1.0, 1.0);
				double d = GroundNavMath.hypot(px - ax * t, pz - az * t);
				if (d < penThick[i]) sum += penCost[i];
			}
		}
		return sum;
	}

	public int penaltyCount() {
		return penaltyCount;
	}

	/**
	 * Penalty cost of the straight line between two cells of a chunk (one sample per metre, the end included), for the abstract level
	 * whose cached intra-chunk estimates know nothing about penalties: a wall lying inside a chunk must still push the abstract path, and
	 * with it the fine corridor, around its ends. 0 when the chunk has no active penalty.
	 */
	double penaltyAlong(GroundNavChunk c, int a, int b, long tick) {
		if (penaltyCount == 0 || c.penaltyUntil < tick) return 0.0;
		double ax = (c.cx << 4) + (a & 15) + 0.5, az = (c.cz << 4) + (a >> 4) + 0.5;
		double bx = (c.cx << 4) + (b & 15) + 0.5, bz = (c.cz << 4) + (b >> 4) + 0.5;
		double len = GroundNavMath.hypot(bx - ax, bz - az);
		int k = Math.max(1, (int) Math.ceil(len));
		double step = len / k, sum = 0.0;
		for (int s = 1; s <= k; s++) {
			double t = (double) s / k;
			sum += penaltyAt(ax + (bx - ax) * t, az + (bz - az) * t, tick);
		}
		return sum * step;
	}

	/** Drops penalties that expired (call occasionally; lookups skip them anyway). */
	public void expirePenalties(long tick) {
		int w = 0;
		for (int i = 0; i < penaltyCount; i++) {
			if (penUntil[i] < tick) continue;
			penX[w] = penX[i];
			penZ[w] = penZ[i];
			penR[w] = penR[i];
			penAx[w] = penAx[i];
			penAz[w] = penAz[i];
			penThick[w] = penThick[i];
			penCost[w] = penCost[i];
			penUntil[w] = penUntil[i];
			penTeam[w] = penTeam[i];
			w++;
		}
		penaltyCount = w;
	}
}
