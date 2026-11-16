package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircTopology;

/**
 * AIRC-3: what is known of one ship's air chambers at one moment, for the queries of any thread: its pools, how high the
 * water stands in each (a world height: the water's surface is level whatever way the ship lies), and where the ship lies.
 * Never changed once made.
 */
public final class AircShipView {
	public final long shipId;
	public final AircTopology topology;
	/** Per pool: the world height of its water surface; negative infinity = no water in it. */
	public final double[] surfaceY;
	/** Per pool: m3 of water in it (for what draws it). */
	public final double[] water;
	/** World to shipyard coordinates: local = (m[0..2] . w + m[3], m[4..6] . w + m[7], m[8..10] . w + m[11]). */
	public final double[] toShip;
	/** The same the other way: shipyard to world. */
	public final double[] toWorld;
	/** The world height of the sea about the ship (NaN: none found). */
	public final double seaY;
	/**
	 * Client: the faces water is seen through, six numbers each: a cell of the grid, a side of it (0 -x, 1 +x, 2 -y, 3 +y,
	 * 4 -z, 5 +z), the pool whose water lies beyond that side (-1: the sea), and the opening the face is of (-1: none, it
	 * is behind a see-through block). A pane of glass in the hull, a doorway to the
	 * outside: the world's water has no face there (it knows nothing of the ship), so it is drawn.
	 */
	public final int[] faces;
	/**
	 * Client: the cells of the grid (x y z each) whose block holds water out without filling its cell: a shut door, a slab, a
	 * panel. They are hull to the chambers, a whole cell each; the water of the room beside one is drawn on into the near
	 * half of its cell, up to the block itself (else a strip of dry floor lay along every shut door of a flooded room).
	 */
	public final int[] part;
	public final double minX, minY, minZ, maxX, maxY, maxZ;

	public AircShipView(long shipId, AircTopology topology, double[] surfaceY, double[] water, double[] toShip, double[] toWorld, double seaY, int[] faces, int[] part) {
		this.faces = faces;
		this.part = part;
		this.shipId = shipId;
		this.topology = topology;
		this.surfaceY = surfaceY;
		this.water = water;
		this.toShip = toShip;
		this.toWorld = toWorld;
		this.seaY = seaY;
		// the world box of the grid's eight corners
		double x0 = Double.POSITIVE_INFINITY, y0 = x0, z0 = x0, x1 = Double.NEGATIVE_INFINITY, y1 = x1, z1 = x1;
		for (int c = 0; c < 8; c++) {
			double lx = topology.ox + ((c & 1) == 0 ? 0 : topology.nx), ly = topology.oy + ((c & 2) == 0 ? 0 : topology.ny), lz = topology.oz + ((c & 4) == 0 ? 0 : topology.nz);
			double wx = toWorld[0] * lx + toWorld[1] * ly + toWorld[2] * lz + toWorld[3];
			double wy = toWorld[4] * lx + toWorld[5] * ly + toWorld[6] * lz + toWorld[7];
			double wz = toWorld[8] * lx + toWorld[9] * ly + toWorld[10] * lz + toWorld[11];
			x0 = Math.min(x0, wx);
			y0 = Math.min(y0, wy);
			z0 = Math.min(z0, wz);
			x1 = Math.max(x1, wx);
			y1 = Math.max(y1, wy);
			z1 = Math.max(z1, wz);
		}
		minX = x0;
		minY = y0;
		minZ = z0;
		maxX = x1;
		maxY = y1;
		maxZ = z1;
	}

	/**
	 * The pool a world point is in, or -1. A point inside a hull block that does not fill its cell (a slab of the floor, a door)
	 * belongs to the pool lying against the half of the cell the point is in: the inner half of a door is the cabin, the outer
	 * half is the sea.
	 */
	public int poolAt(double x, double y, double z) {
		if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) return -1;
		final double[] m = toShip;
		return poolAtShip(m[0] * x + m[1] * y + m[2] * z + m[3], m[4] * x + m[5] * y + m[6] * z + m[7], m[8] * x + m[9] * y + m[10] * z + m[11]);
	}

	/** The same for a point given in the shipyard's own coordinates (whoever has the ship's place of this very frame asks so). */
	public int poolAtShip(double lx, double ly, double lz) {
		double fx = Math.floor(lx), fy = Math.floor(ly), fz = Math.floor(lz);
		int gx = (int) fx - topology.ox, gy = (int) fy - topology.oy, gz = (int) fz - topology.oz;
		if (gx < 1 || gy < 1 || gz < 1 || gx >= topology.nx - 1 || gy >= topology.ny - 1 || gz >= topology.nz - 1) return -1;
		int u = topology.unitAt(gx, gy, gz);
		if (u >= 0) return topology.unitPool[u];
		if (u != AircTopology.CELL_SOLID) return -1;
		int q = poolOfCell(lx - fx < 0.5 ? gx - 1 : gx + 1, gy, gz);
		if (q < 0) q = poolOfCell(gx, ly - fy < 0.5 ? gy - 1 : gy + 1, gz);
		if (q < 0) q = poolOfCell(gx, gy, lz - fz < 0.5 ? gz - 1 : gz + 1);
		// ... and failing those, the pool on any other side. A step of a stair between two decks stands in a cell with hull on
		// the three nearer sides; with no chamber found there the world's water ruled, and under the waterline that is the sea:
		// someone on the stairs was slowed as if wading (seen in the user's game).
		if (q < 0) q = poolOfCell(lx - fx < 0.5 ? gx + 1 : gx - 1, gy, gz);
		if (q < 0) q = poolOfCell(gx, ly - fy < 0.5 ? gy + 1 : gy - 1, gz);
		if (q < 0) q = poolOfCell(gx, gy, lz - fz < 0.5 ? gz + 1 : gz - 1);
		return q;
	}

	private int poolOfCell(int gx, int gy, int gz) {
		int u = topology.unitAt(gx, gy, gz);
		return u >= 0 ? topology.unitPool[u] : -1;
	}

	/**
	 * The water surface that rules at a world point: NaN when the point is in none of this ship's chambers (the world's own
	 * water rules), otherwise the world height of the water surface of the chamber it is in (negative infinity: no water).
	 */
	public double surfaceAt(double x, double y, double z) {
		int q = poolAt(x, y, z);
		return q < 0 ? Double.NaN : surfaceY[q];
	}

	/** The shipyard coordinates of a world point, into out. */
	public void toShip(double x, double y, double z, double[] out) {
		final double[] m = toShip;
		out[0] = m[0] * x + m[1] * y + m[2] * z + m[3];
		out[1] = m[4] * x + m[5] * y + m[6] * z + m[7];
		out[2] = m[8] * x + m[9] * y + m[10] * z + m[11];
	}
}
