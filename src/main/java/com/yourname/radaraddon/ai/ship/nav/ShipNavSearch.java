package com.yourname.radaraddon.ai.ship.nav;

/**
 * One stepped route search (card section 3.3): an 8-connected A* over the chart cells with the octile heuristic (admissible: every
 * step costs at least a cell), run by {@link #step(ShipNavBudget)} a bounded number of expansions per tick, pausing (status SEARCHING)
 * whenever the cells around the node to expand are not sampled yet (it queues them and returns, so terrain always arrives through the
 * shared budget).
 * <p>Phases: PREP samples the start and goal surroundings, moves a start inside the clearance band to the nearest cell that has the
 * clearance (24 cells), and a goal on land / in shallow water to the nearest navigable cell by Euclidean distance (48 cells); SEARCH
 * expands; DONE holds the {@link ShipRoute}. Reaching the (moved) goal gives FOUND; an exhausted or capped search gives PARTIAL to the
 * expanded cell nearest the asked goal; a start with no navigable water in reach gives NO_PATH.
 * <p>Cells are passable when their chart clearance (centre to the nearest blocked sample) is at least the planning clearance plus the
 * chart's point margin; cells within three cells of that limit cost up to 25 % more, so routes prefer the middle of channels and
 * ties break the same way everywhere. Expansions are limited to {@code maxExpansions} (250 000: ~10 MB of nodes, 63 ticks at 4000)
 * and to a disc of {@code 0.75 * distance + 2000 m} around the midpoint of start and goal, so an island-locked goal cannot flood the
 * chart.
 */
public final class ShipNavSearch {
	private static final int PREP = 0, SEARCH = 1, DONE = 2;
	private static final int[] DX = { 1, -1, 0, 0, 1, 1, -1, -1 }, DZ = { 0, 0, 1, -1, 1, -1, 1, -1 };
	private static final double SQRT2 = Math.sqrt(2.0);

	public final ShipNavMap map;
	public final ShipNavLayer layer;
	public final double clearance, turnRadius, startX, startZ, askedX, askedZ;
	public int maxExpansions = 250000;
	/**
	 * Weight on the heuristic (weighted A*): 1.1 bounds the route at 110 % of the grid optimum and cuts the explored area, which is
	 * what costs terrain samples, by several times in an archipelago (string pulling takes most of the remaining excess back).
	 */
	public double heuristicWeight = 1.1;
	public long expansions;
	private final double cNode, cell, boxRadius, midX, midZ;
	private final int reach;
	private int phase = PREP;
	private ShipNavStatus status = ShipNavStatus.SEARCHING;
	private ShipRoute route;
	private ShipNavNodes nodes;
	private ShipNavHeap heap;
	private int startCx, startCz, goalCx, goalCz, startNode = -1, bestNode = -1;
	private double bestDist = Double.POSITIVE_INFINITY;
	private boolean goalMoved, goalBoxed, startMoved;

	ShipNavSearch(ShipNavMap map, ShipNavLayer layer, double clearance, double turnRadius, double sx, double sz, double gx, double gz) {
		this.map = map;
		this.layer = layer;
		this.clearance = clearance;
		this.turnRadius = turnRadius;
		this.startX = sx;
		this.startZ = sz;
		this.askedX = gx;
		this.askedZ = gz;
		this.cell = map.cell;
		this.cNode = clearance + map.pointMargin;
		this.reach = (int) Math.ceil(cNode / cell) + 2;
		this.startCx = map.cellOf(sx);
		this.startCz = map.cellOf(sz);
		this.goalCx = map.cellOf(gx);
		this.goalCz = map.cellOf(gz);
		this.midX = 0.5 * (sx + gx);
		this.midZ = 0.5 * (sz + gz);
		this.boxRadius = 0.75 * ShipNavMath.hypot(gx - sx, gz - sz) + 2000.0;
	}

	public ShipNavStatus status() {
		return status;
	}

	/** The route once the status is FOUND / PARTIAL (NO_PATH gives an empty route), null while SEARCHING. */
	public ShipRoute route() {
		return route;
	}

	public boolean done() {
		return phase == DONE;
	}

	/** Advances the search within the tick's remaining budget; returns the status. */
	public ShipNavStatus step(ShipNavBudget budget) {
		if (phase == DONE) return status;
		map.service(budget);
		if (phase == PREP && !prep()) return status;
		while (phase == SEARCH && budget.expandLeft()) {
			if (heap.isEmpty()) {
				finish(bestNode, bestNode >= 0 && bestNode != startNode ? ShipNavStatus.PARTIAL : ShipNavStatus.NO_PATH);
				break;
			}
			int n = heap.peekNode();
			if (nodes.closed[n] || heap.peekG() > nodes.g[n] + 1.0e-9) {
				heap.pop();
				continue;
			}
			int cx = nodes.cx[n], cz = nodes.cz[n];
			if (!map.ready(cx, cz, reach + 1)) break;
			heap.pop();
			nodes.closed[n] = true;
			budget.expand();
			expansions++;
			if (cx == goalCx && cz == goalCz) {
				finish(n, ShipNavStatus.FOUND);
				break;
			}
			double dist = ShipNavMath.hypot(map.centre(cx) - askedX, map.centre(cz) - askedZ);
			if (dist < bestDist - 1.0e-9) {
				bestDist = dist;
				bestNode = n;
			}
			if (expansions >= maxExpansions) {
				finish(bestNode, ShipNavStatus.PARTIAL);
				break;
			}
			for (int d = 0; d < 8; d++) {
				int nx = cx + DX[d], nz = cz + DZ[d];
				double wx = map.centre(nx), wz = map.centre(nz);
				if (ShipNavMath.hypot(wx - midX, wz - midZ) > boxRadius) continue;
				double cl = map.clearance(layer, nx, nz, reach);
				if (cl < cNode) continue;
				double narrow = cl - cNode;
				double penalty = narrow >= 3.0 * cell ? 0.0 : 0.25 * (1.0 - narrow / (3.0 * cell));
				double ng = nodes.g[n] + (d < 4 ? cell : cell * SQRT2) * (1.0 + penalty);
				int m = nodes.get(ShipNavNodes.key(nx, nz), nx, nz);
				if (nodes.closed[m] || ng >= nodes.g[m] - 1.0e-9) continue;
				nodes.g[m] = ng;
				nodes.parent[m] = n;
				heap.push(m, ng, ng + heuristic(nx, nz));
			}
		}
		return status;
	}

	private double heuristic(int cx, int cz) {
		int dx = Math.abs(cx - goalCx), dz = Math.abs(cz - goalCz);
		int hi = Math.max(dx, dz), lo = Math.min(dx, dz);
		return heuristicWeight * cell * (hi + (SQRT2 - 1.0) * lo);
	}

	/** Start / goal preparation; false while terrain is pending. */
	private boolean prep() {
		if (!map.ready(startCx, startCz, reach) || !map.ready(goalCx, goalCz, reach)) return false;
		double sc = map.clearance(layer, startCx, startCz, reach);
		if (sc < 0.0) return false;
		if (sc < cNode) {
			long found = nearest(startCx, startCz, 24);
			if (found == PENDING_CELL) return false;
			if (found == NO_CELL) {
				route = new ShipRoute();
				route.status = ShipNavStatus.NO_PATH;
				route.askedX = askedX;
				route.askedZ = askedZ;
				route.goalX = askedX;
				route.goalZ = askedZ;
				route.clearance = clearance;
				status = ShipNavStatus.NO_PATH;
				phase = DONE;
				return false;
			}
			startCx = (int) (found >> 32);
			startCz = (int) found;
			startMoved = true;
		}
		double gc = map.clearance(layer, goalCx, goalCz, reach);
		if (gc < 0.0) return false;
		if (gc < cNode) {
			long found = nearest(goalCx, goalCz, 48);
			if (found == PENDING_CELL) return false;
			if (found == NO_CELL) goalBoxed = true;
			else {
				goalCx = (int) (found >> 32);
				goalCz = (int) found;
				goalMoved = true;
			}
		}
		nodes = new ShipNavNodes(4096);
		heap = new ShipNavHeap(4096);
		startNode = nodes.get(ShipNavNodes.key(startCx, startCz), startCx, startCz);
		nodes.g[startNode] = 0.0;
		heap.push(startNode, 0.0, heuristic(startCx, startCz));
		bestNode = startNode;
		bestDist = ShipNavMath.hypot(map.centre(startCx) - askedX, map.centre(startCz) - askedZ);
		phase = SEARCH;
		return true;
	}

	private static final long PENDING_CELL = Long.MIN_VALUE, NO_CELL = Long.MIN_VALUE + 1;

	/**
	 * Nearest passable cell to (cx, cz) by Euclidean distance within maxRing rings (deterministic ring order, a ring is only left once no
	 * further ring can hold a closer cell); packs the cell as {@code x << 32 | z}, or NO_CELL / PENDING_CELL (terrain still queued).
	 */
	private long nearest(int cx, int cz, int maxRing) {
		double best = Double.POSITIVE_INFINITY;
		int bx = 0, bz = 0;
		for (int r = 1; r <= maxRing; r++) {
			if (best <= r) break;
			for (int i = -r; i <= r; i++)
				for (int j = -r; j <= r; j++) {
					if (Math.abs(i) != r && Math.abs(j) != r) continue;
					int x = cx + i, z = cz + j;
					double cl = map.clearance(layer, x, z, reach);
					if (cl < 0.0) return PENDING_CELL;
					if (cl < cNode) continue;
					double d = Math.sqrt((double) i * i + (double) j * j);
					if (d < best - 1.0e-9) {
						best = d;
						bx = x;
						bz = z;
					}
				}
		}
		if (best == Double.POSITIVE_INFINITY) return NO_CELL;
		return ((long) bx << 32) | (bz & 0xffffffffL);
	}

	private void finish(int endNode, ShipNavStatus st) {
		phase = DONE;
		status = st;
		if (endNode < 0 || st == ShipNavStatus.NO_PATH) {
			route = new ShipRoute();
			route.status = ShipNavStatus.NO_PATH;
			status = ShipNavStatus.NO_PATH;
			route.askedX = askedX;
			route.askedZ = askedZ;
			route.goalX = askedX;
			route.goalZ = askedZ;
			route.clearance = clearance;
			route.expansions = expansions;
			return;
		}
		int count = 0;
		for (int n = endNode; n >= 0; n = nodes.parent[n]) count++;
		double[] px = new double[count + 2], pz = new double[count + 2];
		int k = count;
		for (int n = endNode; n >= 0; n = nodes.parent[n]) {
			k--;
			px[k] = map.centre(nodes.cx[n]);
			pz[k] = map.centre(nodes.cz[n]);
		}
		int n = count;
		// exact start: the ship's own position when it already has the clearance
		if (!startMoved) {
			px[0] = startX;
			pz[0] = startZ;
		}
		// exact goal when the asked point itself is usable
		if (st == ShipNavStatus.FOUND && !goalMoved && layer.clearAt(askedX, askedZ, reach) >= clearance) {
			px[n - 1] = askedX;
			pz[n - 1] = askedZ;
		}
		if (n == 1) {
			px[1] = px[0];
			pz[1] = pz[0];
			n = 2;
		}
		ShipNavSmoother sm = new ShipNavSmoother(layer, reach, clearance, turnRadius);
		route = sm.build(px, pz, n);
		route.status = st;
		route.askedX = askedX;
		route.askedZ = askedZ;
		route.goalX = route.x[route.n() - 1];
		route.goalZ = route.z[route.n() - 1];
		route.clearance = clearance;
		route.expansions = expansions;
		nodes = null;
		heap = null;
	}
}
