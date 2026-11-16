package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircTopology;

/**
 * AIRC-3: what is known of one ship's air chambers at one moment, for the queries of any thread: its pools, which of them the
 * sea has a way into, and where the ship lies. Never changed once made.
 */
public final class AircShipView {
	public final long shipId;
	public final AircTopology topology;
	/** Per pool: the sea reaches it through an opening under water (v1: such a pool is left to the world's own water). */
	public final boolean[] flooded;
	/** World to shipyard coordinates: local = (m[0..2] . w + m[3], m[4..6] . w + m[7], m[8..10] . w + m[11]). */
	public final double[] toShip;
	/** The same the other way: shipyard to world. */
	public final double[] toWorld;
	public final double minX, minY, minZ, maxX, maxY, maxZ;
	public final int dryPools;

	public AircShipView(long shipId, AircTopology topology, boolean[] flooded, double[] toShip, double[] toWorld) {
		this.shipId = shipId;
		this.topology = topology;
		this.flooded = flooded;
		this.toShip = toShip;
		this.toWorld = toWorld;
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
		int dry = 0;
		for (boolean f : flooded) if (!f) dry++;
		dryPools = dry;
	}

	/** The same chambers with the ship somewhere else. */
	public AircShipView moved(double[] toShip, double[] toWorld) {
		return new AircShipView(shipId, topology, flooded, toShip, toWorld);
	}

	/**
	 * Is this world point in a chamber of this ship that the sea has no way into? A point inside a hull block (a slab of the
	 * floor, a door) counts when a dry chamber lies against that block.
	 */
	public boolean dry(double x, double y, double z) {
		if (dryPools == 0 || x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) return false;
		final double[] m = toShip;
		int gx = (int) Math.floor(m[0] * x + m[1] * y + m[2] * z + m[3]) - topology.ox;
		int gy = (int) Math.floor(m[4] * x + m[5] * y + m[6] * z + m[7]) - topology.oy;
		int gz = (int) Math.floor(m[8] * x + m[9] * y + m[10] * z + m[11]) - topology.oz;
		if (gx < 1 || gy < 1 || gz < 1 || gx >= topology.nx - 1 || gy >= topology.ny - 1 || gz >= topology.nz - 1) return false;
		int u = topology.unitAt(gx, gy, gz);
		if (u >= 0) return !flooded[topology.unitPool[u]];
		if (u != AircTopology.CELL_SOLID) return false;
		return dryCell(gx - 1, gy, gz) || dryCell(gx + 1, gy, gz) || dryCell(gx, gy - 1, gz) || dryCell(gx, gy + 1, gz) || dryCell(gx, gy, gz - 1) || dryCell(gx, gy, gz + 1);
	}

	private boolean dryCell(int gx, int gy, int gz) {
		int u = topology.unitAt(gx, gy, gz);
		return u >= 0 && !flooded[topology.unitPool[u]];
	}
}
