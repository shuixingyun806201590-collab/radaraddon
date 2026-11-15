package com.yourname.radaraddon.airc;

/**
 * AIRC: one hull cut into units, pools and openings, an immutable snapshot (the physics thread reads it while the server thread builds
 * the next). {@link #units} are the interior boxes; {@link #portals} the rectangles they share with each other and with the exterior;
 * {@link #envelope} / {@link #bvh} the solid and interior cells together (what displaces the sea); {@link #cellUnit} the unit of every
 * grid cell ({@link #CELL_EXTERIOR}, {@link #CELL_SOLID} or a unit index).
 * <p>
 * A pool (a compartment, 气室) is the set of units of one room: one body of water with one level, one air space. The segmenter
 * finds the rooms cell by cell (the interior cut at its throats: doorways, hatches, shell holes, passages; each throat joins the
 * largest room it touches) and boxes each room on its own, so no unit lies in two rooms and the opening on the far side of a
 * doorway's cells is the one orifice between the two rooms. Top-level.
 */
public final class AircTopology {
	public static final int CELL_EXTERIOR = -1, CELL_SOLID = -2;
	public final int nx, ny, nz, ox, oy, oz;
	public final AircBox[] units;
	public final AircPortal[] portals;
	/** For each unit, the indices of its portals. */
	public final int[][] unitPortals;
	public final AircBox[] envelope;
	public final AircBvh bvh;
	public final int[] cellUnit;
	public final int solidCells, interiorCells;
	/** The pool of each unit; the units of each pool (ascending); the volume of each pool, m3. */
	public final int[] unitPool;
	public final int[][] poolUnits;
	public final double[] poolVolume;

	public AircTopology(AircGrid grid, AircBox[] units, AircPortal[] portals, AircBox[] envelope, int[] cellUnit, int[] unitPool, int solidCells,
			int interiorCells) {
		this.nx = grid.nx;
		this.ny = grid.ny;
		this.nz = grid.nz;
		this.ox = grid.ox;
		this.oy = grid.oy;
		this.oz = grid.oz;
		this.units = units;
		this.portals = portals;
		this.envelope = envelope;
		this.cellUnit = cellUnit;
		this.solidCells = solidCells;
		this.interiorCells = interiorCells;
		this.bvh = new AircBvh(envelope);
		int[] n = new int[units.length];
		for (AircPortal p : portals) {
			if (p.a >= 0) n[p.a]++;
			if (p.b >= 0) n[p.b]++;
		}
		unitPortals = new int[units.length][];
		for (int i = 0; i < units.length; i++) unitPortals[i] = new int[n[i]];
		java.util.Arrays.fill(n, 0);
		for (int i = 0; i < portals.length; i++) {
			AircPortal p = portals[i];
			if (p.a >= 0) unitPortals[p.a][n[p.a]++] = i;
			if (p.b >= 0) unitPortals[p.b][n[p.b]++] = i;
		}
		if (unitPool.length != units.length) throw new IllegalArgumentException("unitPool of " + unitPool.length + " for " + units.length + " units");
		this.unitPool = unitPool;
		int pools = 0;
		for (int q : unitPool) pools = Math.max(pools, q + 1);
		int[] size = new int[pools];
		for (int u = 0; u < units.length; u++) size[unitPool[u]]++;
		poolUnits = new int[pools][];
		poolVolume = new double[pools];
		for (int q = 0; q < pools; q++) poolUnits[q] = new int[size[q]];
		java.util.Arrays.fill(size, 0);
		for (int u = 0; u < units.length; u++) {
			int q = unitPool[u];
			poolUnits[q][size[q]++] = u;
			poolVolume[q] += units[u].volume();
		}
	}

	public int pools() {
		return poolUnits.length;
	}

	/** The pool on a portal's negative / positive side, or {@link AircPortal#EXTERIOR}. */
	public int poolA(AircPortal p) {
		return p.a < 0 ? AircPortal.EXTERIOR : unitPool[p.a];
	}

	public int poolB(AircPortal p) {
		return p.b < 0 ? AircPortal.EXTERIOR : unitPool[p.b];
	}

	/** True when the portal lies inside one pool (no flow is computed through it). */
	public boolean internal(AircPortal p) {
		return p.a >= 0 && p.b >= 0 && unitPool[p.a] == unitPool[p.b];
	}

	public int index(int x, int y, int z) {
		return x + nx * (z + nz * y);
	}

	/** The unit of a grid cell; outside the grid is exterior. */
	public int unitAt(int x, int y, int z) {
		if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) return CELL_EXTERIOR;
		return cellUnit[index(x, y, z)];
	}

	/** Everything the hull can displace: solid and interior cells, m3. */
	public double envelopeVolume() {
		return bvh.totalVolume();
	}
}
