package com.yourname.radaraddon.ai.ground.nav;

/**
 * One time-sliced hierarchical route search (PL-007 L3 "分层 A*"): {@link #step(GroundNavBudget)} advances it a bounded number of
 * units per tick and pauses (status SEARCHING) whenever a chunk layer it needs is not built yet, so terrain and builds always arrive
 * through the shared budget.
 * <p>Phases:
 * <ol>
 * <li>PREP: derived layers around start and goal; the start is snapped to the nearest cell with the hull's clearance within 6 cells
 * (none: NO_PATH), the goal within 16 cells (none: the search runs to the asked cell and ends PARTIAL). Start and goal within two
 * chunks of each other skip the abstract level: the corridor is the chunk box around them plus one ring.</li>
 * <li>ABSTRACT: A* over the chunks' entrance nodes (HPA*): successors are the other entrances of the same chunk at the cached directed
 * intra-chunk cost, the mirror entrance across the border at the real edge cost, and the goal (from the goal chunk) at the cost of a
 * reverse Dijkstra from the goal cell. Roots are the start chunk's entrances at the cost of a Dijkstra from the start cell. The
 * heuristic is the Euclidean distance x the cheapest cost per metre (admissible). Each expansion costs {@link GroundNavBudget#ABSTRACT_UNITS}.
 * The chunks on the abstract path form the corridor; an exhausted or capped search takes the closed node nearest the goal.</li>
 * <li>FINE: 8-connected A* over cells restricted to the corridor chunks (the abstract path's chunks and their neighbours: two rings
 * for routes up to {@code wideCorridorUpTo}, one beyond), octile heuristic x {@code fineHeuristic} (x 1.02), real edge costs with penalties; FOUND at the goal cell, else PARTIAL at the closed cell
 * nearest the goal (cap {@code maxFine} expansions); when the abstract level said connected but the corridor was not, the corridor is
 * widened to two rings once and the fine search rerun.</li>
 * <li>PULL: string pulling of the cell path (time-sliced in {@link GroundNavSmoother}), then fillets and the speed profile in one go.</li>
 * </ol>
 * Node tables are kept per search object and reused across searches of the same vehicle ({@link #begin}).
 */
public final class GroundNavSearch {
	private static final int PREP = 0, ABSTRACT = 1, FINE = 2, PULL = 3, DONE = 4;
	private static final int[] DX = { 1, -1, 0, 0, 1, 1, -1, -1 }, DZ = { 0, 0, 1, -1, 1, -1, 1, -1 };
	private static final double SQRT2 = Math.sqrt(2.0), INV_DIAGONAL = 1.0 / SQRT2;
	private static final long GOAL_KEY = Long.MIN_VALUE;
	public final GroundNavMap map;
	public final GroundNavRules rules;
	public int maxAbstract = 20000, maxFine = 60000, shortChunks = 2;
	/** Routes up to this straight-line distance get a two-chunk corridor ring (roads and detours beside the abstract path), longer ones one. */
	public double wideCorridorUpTo = 400.0;
	public double fineWeight = 1.02;
	/**
	 * Cost per metre the fine heuristic assumes: 0.85 rather than the admissible 0.7 (road) so a corridor without roads is not explored
	 * almost completely; the length gates of the harness bound what this costs.
	 */
	public double fineHeuristic = 0.85;
	/**
	 * Cost per metre the abstract level assumes between an entrance and the goal: 1.25 (weighted A*: a little over open ground, under
	 * hills) rather than the admissible 0.7 (road); the abstract path only picks the corridor (one to two chunk rings wide) and the
	 * corridor's fine search finds the exact path. Abstract expansions are cheap, but each new chunk they reach costs derived-layer
	 * builds, so the inflation is what keeps big-map planning in seconds.
	 */
	public double abstractHeuristic = 1.25;
	private final GroundNavNodes an = new GroundNavNodes(1024), fn = new GroundNavNodes(4096);
	private final GroundNavHeap ah = new GroundNavHeap(1024), fh = new GroundNavHeap(4096);
	public final GroundNavSmoother smoother;
	private final double[] goalDist = new double[128];
	private double startX, startZ, askedX, askedZ;
	private int phase = DONE, status = GroundNavStatus.NO_PATH, prepStep;
	private int sx, sz, gx, gz, askX, askZ;
	private boolean goalSnapped;
	private long[] corridor = new long[0];
	private int corridorCount;
	private int goalNode = -1, abestNode = -1, fbestNode = -1, fgoalNode = -1;
	private double abestDist, fbestH;
	private long abstractExpansions, fineExpansions;
	private int planTicks;
	private long lastTick = -1;
	private GroundRoute route;
	private double[] pathX, pathZ;
	private int pathN;
	private GroundNavChunk lastChunk;
	/** Ticks spent per phase (PREP, ABSTRACT, FINE, PULL) of the current search, for the report. */
	public final int[] phaseTicks = new int[5];
	/**
	 * GV-16: the last search ended NO_PATH because no cell within 6 of the start had the hull's clearance; then {@link #startClear8} is the
	 * widest clearance found there (1/8 m units, −1 = not derived). The in-game "no path" line says which (11-03: every town tank "no path").
	 */
	public boolean startBlocked;
	public int startClear8 = -1;

	public GroundNavSearch(GroundNavMap map) {
		this(map, map.rules);
	}

	/**
	 * GV-20: a search for a hull with its own rules on a shared map ({@link GroundNavRules#forModel}: the wheeled IFV on the T-72 map) —
	 * the start / goal snap, the fine search and the smoother keep that hull's clearance; the chunk graph stays the map's. Before, the
	 * car's routes kept only the T-72's clearance, its follower found them "blocked" and replanned the same route every second.
	 */
	public GroundNavSearch(GroundNavMap map, GroundNavRules hull) {
		this.map = map;
		this.rules = hull == null ? map.rules : hull;
		this.smoother = new GroundNavSmoother(map, rules);
	}

	/** Starts a new search from (sx, sz) to (gx, gz) (world coordinates). */
	public void begin(double sx, double sz, double gx, double gz) {
		startX = sx;
		startZ = sz;
		askedX = gx;
		askedZ = gz;
		this.sx = GroundNavMath.floor(sx);
		this.sz = GroundNavMath.floor(sz);
		askX = GroundNavMath.floor(gx);
		askZ = GroundNavMath.floor(gz);
		this.gx = askX;
		this.gz = askZ;
		goalSnapped = false;
		phase = PREP;
		prepStep = 0;
		status = GroundNavStatus.SEARCHING;
		corridorCount = 0;
		goalNode = -1;
		abestNode = -1;
		fbestNode = -1;
		fgoalNode = -1;
		abestDist = Double.POSITIVE_INFINITY;
		fbestH = Double.POSITIVE_INFINITY;
		abstractExpansions = 0;
		fineExpansions = 0;
		abstractUsed = false;
		widened = false;
		corridorRing = GroundNavMath.hypot(gx - sx, gz - sz) <= wideCorridorUpTo ? 2 : 1;
		corridorEnd = -1;
		planTicks = 0;
		lastTick = -1;
		java.util.Arrays.fill(phaseTicks, 0);
		route = null;
		an.clear();
		fn.clear();
		ah.clear();
		fh.clear();
		lastChunk = null;
	}

	public boolean done() {
		return phase == DONE;
	}

	public int status() {
		return status;
	}

	/** The route once done (never null then; NO_PATH gives an empty route). */
	public GroundRoute route() {
		return route;
	}

	public long fineExpansions() {
		return fineExpansions;
	}

	public long abstractExpansions() {
		return abstractExpansions;
	}

	public int corridorChunks() {
		return corridorCount;
	}

	/** Advances the search within the tick's remaining budget; returns the status. */
	public int step(GroundNavBudget budget) {
		if (phase == DONE) return status;
		if (budget.tick != lastTick) {
			lastTick = budget.tick;
			planTicks++;
			phaseTicks[phase]++;
		}
		if (phase == PREP && !prep(budget)) return status;
		if (phase == ABSTRACT && !abstractStep(budget)) return status;
		if (phase == FINE && !corridorReady(budget)) return status;
		if (phase == FINE && !fineStep(budget)) return status;
		if (phase == PULL) {
			if (!smoother.pull(budget)) return status;
			route = new GroundRoute();
			route.askedX = askedX;
			route.askedZ = askedZ;
			smoother.finish(route);
			route.status = status;
			route.expansions = fineExpansions;
			route.abstractExpansions = abstractExpansions;
			route.corridorChunks = corridorCount;
			route.planTicks = planTicks;
			phase = DONE;
		}
		return status;
	}

	private void finishNoPath() {
		status = GroundNavStatus.NO_PATH;
		route = new GroundRoute();
		route.askedX = askedX;
		route.askedZ = askedZ;
		route.status = status;
		route.planTicks = planTicks;
		phase = DONE;
	}

	// ---------------------------------------------------------------- PREP

	private boolean prep(GroundNavBudget budget) {
		long tick = budget.tick;
		if (prepStep == 0) {
			boolean a = map.ensureDerivedAround(startX, startZ, 1, budget);
			boolean b = map.ensureDerivedAround(askedX, askedZ, 1, budget);
			if (!a || !b) return false;
			startBlocked = false;
			if (!snap(sx, sz, 6)) {
				startBlocked = true;
				startClear8 = widest(sx, sz, 6);
				finishNoPath();
				return false;
			}
			sx = snapX;
			sz = snapZ;
			if (snap(askX, askZ, 16)) {
				gx = snapX;
				gz = snapZ;
				goalSnapped = true;
			}
			prepStep = 1;
		}
		int scx = sx >> 4, scz = sz >> 4, gcx = gx >> 4, gcz = gz >> 4;
		if (Math.max(Math.abs(scx - gcx), Math.abs(scz - gcz)) <= shortChunks) {
			int x0 = Math.min(scx, gcx) - 1, x1 = Math.max(scx, gcx) + 1, z0 = Math.min(scz, gcz) - 1, z1 = Math.max(scz, gcz) + 1;
			boolean ok = true;
			corridorCount = 0;
			for (int cz = z0; cz <= z1; cz++) {
				for (int cx = x0; cx <= x1; cx++) {
					if (!map.ensureDerived(map.chunk(cx, cz), budget)) ok = false;
					addCorridor(GroundNavMath.chunkKey(cx, cz));
				}
			}
			if (!ok) return false;
			sortCorridor();
			beginFine();
			phase = FINE;
			return true;
		}
		if (prepStep == 1) {
			// expansion cap: a goal that could not even be snapped to a drivable cell must not explore the whole loaded world first
			abstractCap = goalSnapped ? maxAbstract : 200;
			GroundNavChunk sc = map.chunk(scx, scz);
			if (!map.ensureGraph(sc, budget)) return false;
			map.dijkstra(sc, GroundNavChunk.index(sx & 15, sz & 15), false, tick);
			for (int i = 0; i < sc.entCount; i++) {
				double d = map.djDist(sc.entCell[i]);
				if (d == Double.POSITIVE_INFINITY) continue;
				relaxAbstract(scx, scz, i, sc, d, -1);
			}
			prepStep = 2;
		}
		if (prepStep == 2) {
			GroundNavChunk gc = map.chunk(gcx, gcz);
			if (!map.ensureGraph(gc, budget)) return false;
			map.dijkstra(gc, GroundNavChunk.index(gx & 15, gz & 15), true, tick);
			for (int i = 0; i < gc.entCount && i < goalDist.length; i++) goalDist[i] = map.djDist(gc.entCell[i]);
			goalNode = an.get(GOAL_KEY, gx, gz);
			prepStep = 3;
		}
		phase = ABSTRACT;
		return true;
	}

	private int snapX, snapZ, abstractCap, corridorRing = 1, corridorEnd = -1;
	private boolean abstractUsed, widened;

	/** Widest clearance (1/8 m) of the cells within Chebyshev {@code radius} of (x, z); −1 when none is derived. */
	private int widest(int x, int z, int radius) {
		int best = -1;
		for (int dz = -radius; dz <= radius; dz++) {
			for (int dx = -radius; dx <= radius; dx++) {
				int e = map.clear8At(x + dx + 0.5, z + dz + 0.5);
				if (e > best) best = e;
			}
		}
		return best;
	}

	/** Nearest cell (ring search by Chebyshev radius, then by true distance) with the hull's clearance into snapX / snapZ; false when none. */
	private boolean snap(int x, int z, int radius) {
		int need = rules.routeNeed8;
		for (int r = 0; r <= radius; r++) {
			double best = Double.POSITIVE_INFINITY;
			for (int dz = -r; dz <= r; dz++) {
				for (int dx = -r; dx <= r; dx++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
					int e = map.clear8At(x + dx + 0.5, z + dz + 0.5);
					if (e < need) continue;
					double d = dx * dx + dz * dz;
					if (d < best) {
						best = d;
						snapX = x + dx;
						snapZ = z + dz;
					}
				}
			}
			if (best < Double.POSITIVE_INFINITY) return true;
		}
		return false;
	}

	// ---------------------------------------------------------------- ABSTRACT

	private static long abstractKey(int cx, int cz, int idx) {
		return ((long) cx << 32) ^ ((long) (cz & 0xffffff) << 8) ^ idx;
	}

	private void relaxAbstract(int cx, int cz, int idx, GroundNavChunk c, double g, int parent) {
		int node = an.get(abstractKey(cx, cz, idx), cx, (cz << 7) | idx);
		if (g >= an.g[node]) return;
		an.g[node] = g;
		an.parent[node] = parent;
		int cell = c.entCell[idx];
		double wx = (cx << 4) + (cell & 15) + 0.5, wz = (cz << 4) + (cell >> 4) + 0.5;
		double h = GroundNavMath.hypot(gx + 0.5 - wx, gz + 0.5 - wz) * abstractHeuristic;
		ah.push(node, g, g + h);
	}

	private boolean abstractStep(GroundNavBudget budget) {
		long tick = budget.tick;
		while (!ah.isEmpty()) {
			if (!budget.expandLeft() || !budget.timeLeft()) return false;
			int u = ah.peekNode();
			double g = ah.peekG();
			if (an.closed[u] || g > an.g[u]) {
				ah.pop();
				continue;
			}
			if (u == goalNode) {
				ah.pop();
				an.closed[u] = true;
				buildCorridor(u);
				return true;
			}
			int cx = an.a[u], cz = an.b[u] >> 7, idx = an.b[u] & 127;
			GroundNavChunk c = map.chunk(cx, cz);
			if (!map.ensureGraph(c, budget)) return false;
			if (idx >= c.entCount) {
				// the chunk's graph was rebuilt with fewer entrances since this node was pushed: drop it
				ah.pop();
				an.closed[u] = true;
				continue;
			}
			int side = c.entSide[idx];
			int ncx = cx + GroundNavMap.SX[side], ncz = cz + GroundNavMap.SZ[side];
			GroundNavChunk nb = map.chunk(ncx, ncz);
			if (!map.ensureGraph(nb, budget)) return false;
			if (!map.ensureIntraRow(c, idx, budget)) return false;
			ah.pop();
			an.closed[u] = true;
			budget.expand(GroundNavBudget.ABSTRACT_UNITS);
			abstractExpansions++;
			int cell = c.entCell[idx];
			double wx = (cx << 4) + (cell & 15) + 0.5, wz = (cz << 4) + (cell >> 4) + 0.5;
			double dist = GroundNavMath.hypot(gx + 0.5 - wx, gz + 0.5 - wz);
			if (dist < abestDist) {
				abestDist = dist;
				abestNode = u;
			}
			int e = c.entCount;
			// stuck penalties are not in the cached intra estimates: charge them along the line between the entrances (a wall inside the
			// chunk, not only at its border, must move the abstract path and the corridor around its ends)
			boolean pen = map.penaltyCount() > 0 && c.penaltyUntil >= tick;
			for (int j = 0; j < e; j++) {
				if (j == idx) continue;
				double cost = c.intra[idx * e + j];
				if (cost == Float.POSITIVE_INFINITY) continue;
				if (pen) cost += map.penaltyAlong(c, cell, c.entCell[j], tick);
				relaxAbstract(cx, cz, j, c, g + cost, u);
			}
			int lx = cell & 15, lz = cell >> 4;
			int mx = side == 0 ? 0 : side == 1 ? 15 : lx, mz = side == 2 ? 0 : side == 3 ? 15 : lz;
			int mcell = GroundNavChunk.index(mx, mz);
			int mi = nb.entrance(side ^ 1, mcell);
			if (mi >= 0) {
				double cost = map.crossingCost(c, cell, nb, mcell, GroundNavMap.SX[side], GroundNavMap.SZ[side], tick);
				if (cost < Double.POSITIVE_INFINITY) relaxAbstract(ncx, ncz, mi, nb, g + cost, u);
			}
			if (cx == (gx >> 4) && cz == (gz >> 4) && idx < goalDist.length) {
				double d = goalDist[idx];
				if (d < Double.POSITIVE_INFINITY && g + d < an.g[goalNode]) {
					an.g[goalNode] = g + d;
					an.parent[goalNode] = u;
					ah.push(goalNode, g + d, g + d);
				}
			}
			if (abstractExpansions >= abstractCap) break;
		}
		// exhausted or capped: corridor to the closed node nearest the goal
		if (abestNode < 0) {
			corridorCount = 0;
			addCorridor(GroundNavMath.chunkKey(sx >> 4, sz >> 4));
			sortCorridor();
		} else {
			buildCorridor(abestNode);
		}
		return true;
	}

	/** The corridor: every chunk on the abstract path plus its eight neighbours (a 48 m band: room for the exact crossing and nearby roads). */
	private void buildCorridor(int node) {
		corridorCount = 0;
		corridorEnd = node;
		abstractUsed = true;
		int n = node;
		while (n >= 0) {
			if (n == goalNode) addCorridorAround(gx >> 4, gz >> 4);
			else addCorridorAround(an.a[n], an.b[n] >> 7);
			n = an.parent[n];
		}
		addCorridorAround(sx >> 4, sz >> 4);
		sortCorridor();
		beginFine();
		phase = FINE;
	}

	private void addCorridorAround(int cx, int cz) {
		int r = corridorRing;
		for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) addCorridor(GroundNavMath.chunkKey(cx + dx, cz + dz));
	}

	private void addCorridor(long key) {
		for (int i = 0; i < corridorCount; i++) if (corridor[i] == key) return;
		if (corridorCount == corridor.length) corridor = java.util.Arrays.copyOf(corridor, Math.max(16, corridor.length * 2));
		corridor[corridorCount++] = key;
	}

	private void sortCorridor() {
		java.util.Arrays.sort(corridor, 0, corridorCount);
	}

	private boolean inCorridor(long key) {
		int lo = 0, hi = corridorCount - 1;
		while (lo <= hi) {
			int mid = (lo + hi) >>> 1;
			long v = corridor[mid];
			if (v < key) lo = mid + 1;
			else if (v > key) hi = mid - 1;
			else return true;
		}
		return false;
	}

	// ---------------------------------------------------------------- FINE

	/** Builds the derived layer of every corridor chunk (resumable); the fine search only moves through built chunks. */
	private boolean corridorReady(GroundNavBudget budget) {
		for (; corridorBuilt < corridorCount; corridorBuilt++) {
			long k = corridor[corridorBuilt];
			if (!map.ensureDerived(map.chunk(GroundNavMath.keyX(k), GroundNavMath.keyZ(k)), budget)) return false;
		}
		return true;
	}

	private int corridorBuilt;

	private void beginFine() {
		corridorBuilt = 0;
		fn.clear();
		fh.clear();
		int s = fn.get(GroundNavMath.chunkKey(sx, sz), sx, sz);
		fn.g[s] = 0.0;
		fh.push(s, 0.0, octile(sx, sz) * fineWeight);
		fbestNode = s;
		fbestH = octile(sx, sz);
		fgoalNode = -1;
	}

	private double octile(int x, int z) {
		int dx = Math.abs(gx - x), dz = Math.abs(gz - z);
		int mn = Math.min(dx, dz), mx = Math.max(dx, dz);
		return (mx + (SQRT2 - 1.0) * mn) * fineHeuristic;
	}

	private GroundNavChunk chunkOf(int x, int z) {
		GroundNavChunk c = lastChunk;
		if (c != null && c.cx == (x >> 4) && c.cz == (z >> 4)) return c;
		c = map.peek(x >> 4, z >> 4);
		lastChunk = c;
		return c;
	}

	private boolean fineStep(GroundNavBudget budget) {
		long tick = budget.tick;
		int need = rules.routeNeed8;
		int cap = Math.max(maxFine, corridorCount * 512);
		// keep the corridor's chunks from being evicted under us (a soft-capped map only evicts chunks unused for two ticks)
		for (int i = 0; i < corridorCount; i++) map.peek(GroundNavMath.keyX(corridor[i]), GroundNavMath.keyZ(corridor[i]));
		while (!fh.isEmpty()) {
			if (!budget.expandLeft() || !budget.timeLeft()) return false;
			int u = fh.peekNode();
			double g = fh.peekG();
			fh.pop();
			if (fn.closed[u] || g > fn.g[u]) continue;
			fn.closed[u] = true;
			budget.expand(1);
			fineExpansions++;
			int ux = fn.a[u], uz = fn.b[u];
			if (ux == gx && uz == gz) {
				fgoalNode = u;
				break;
			}
			double hu = octile(ux, uz);
			if (hu < fbestH) {
				fbestH = hu;
				fbestNode = u;
			}
			GroundNavChunk cu = chunkOf(ux, uz);
			if (cu == null || !cu.derivedDone) continue;
			int iu = GroundNavChunk.index(ux & 15, uz & 15);
			for (int d = 0; d < 8; d++) {
				int vx = ux + DX[d], vz = uz + DZ[d];
				GroundNavChunk cv = (vx >> 4) == cu.cx && (vz >> 4) == cu.cz ? cu : map.peek(vx >> 4, vz >> 4);
				// The seed chunk is in the corridor. Each transition between chunks checks
				// membership, so adjacent cells within this same chunk need no binary search.
				if (cv != cu && (cv == null || !cv.derivedDone || !inCorridor(cv.key))) continue;
				int iv = GroundNavChunk.index(vx & 15, vz & 15);
				if ((cv.clear8[iv] & 0xff) < need) continue;
				long key = GroundNavMath.chunkKey(vx, vz);
				int v = fn.probe(key);
				if (v >= 0 && fn.closed[v]) continue;
				double len = d < 4 ? 1.0 : SQRT2;
				double inv = d < 4 ? 1.0 : INV_DIAGONAL;
				double cost = map.cellEdge(cu, iu, cv, iv, DX[d] * inv, DZ[d] * inv, len, tick);
				if (cost == Double.POSITIVE_INFINITY) continue;
				double ng = g + cost;
				if (v < 0) v = fn.insert(key, vx, vz, v);
				if (ng < fn.g[v]) {
					fn.g[v] = ng;
					fn.parent[v] = u;
					fh.push(v, ng, ng + octile(vx, vz) * fineWeight);
				}
			}
			if (fineExpansions >= cap) break;
		}
		if (fgoalNode < 0 && goalSnapped && abstractUsed && !widened) {
			// the abstract estimates said connected but the fine search found no way inside the corridor: widen it once and retry
			widened = true;
			corridorRing++;
			buildCorridor(corridorEnd);
			return false;
		}
		int end = fgoalNode >= 0 ? fgoalNode : fbestNode;
		status = fgoalNode >= 0 && goalSnapped ? GroundNavStatus.FOUND : GroundNavStatus.PARTIAL;
		if (fgoalNode >= 0 && !goalSnapped) status = GroundNavStatus.PARTIAL;
		// reconstruct
		int count = 0;
		for (int n = end; n >= 0; n = fn.parent[n]) count++;
		if (pathX == null || pathX.length < count) {
			pathX = new double[count + 16];
			pathZ = new double[count + 16];
		}
		int w = count;
		for (int n = end; n >= 0; n = fn.parent[n]) {
			w--;
			pathX[w] = fn.a[n] + 0.5;
			pathZ[w] = fn.b[n] + 0.5;
		}
		pathN = count;
		if (count >= 1) {
			// exact start point when it is drivable, else the snapped cell centre
			if (map.clear8At(startX, startZ) >= need) {
				pathX[0] = startX;
				pathZ[0] = startZ;
			}
			if (status == GroundNavStatus.FOUND && map.clear8At(askedX, askedZ) >= need) {
				pathX[count - 1] = askedX;
				pathZ[count - 1] = askedZ;
			}
		}
		if (count < 2) {
			// start is the end: a two-point route standing still
			pathX[1] = pathX[0];
			pathZ[1] = pathZ[0];
			pathN = 2;
		}
		smoother.begin(pathX, pathZ, pathN, need, budget.tick);
		phase = PULL;
		return true;
	}
}
