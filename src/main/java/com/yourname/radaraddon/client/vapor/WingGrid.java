package com.yourname.radaraddon.client.vapor;

/**
 * VAPOR-1: one ship's occupancy grid for wing extraction. Pure data, no Minecraft types.
 * <p>
 * The grid covers the ship's shipyard bounds plus one empty layer on every side (the padding the outside air is poured in
 * from), so grid index {@code i} on an axis is ship coordinate {@code i - 1} (relative to the bounds' minimum corner).
 * Per cell: whether anything occupies it, and the union of its shape boxes as an interval on each axis in 1/16 block
 * (0..16). Shapes are what the block reports ({@code getShape().toAabbs()}), never the block's id.
 */
public final class WingGrid {
	public static final int UNITS = 16;
	/** Face coverage (in 1/256 of a face) at or above which a cell stops the outside air crossing that face. */
	static final int BLOCK_FACE = 128;

	public final int nx, ny, nz;
	final byte[] occupied;
	/** lo / hi per cell and axis: index {@code cell * 3 + axis}, in 1/16 block. */
	final byte[] lo, hi;

	/** @param sx sy sz the ship's size in blocks (without padding) */
	public WingGrid(int sx, int sy, int sz) {
		nx = sx + 2;
		ny = sy + 2;
		nz = sz + 2;
		int n = nx * ny * nz;
		occupied = new byte[n];
		lo = new byte[n * 3];
		hi = new byte[n * 3];
	}

	public int size() { return nx * ny * nz; }

	public int dim(int axis) { return axis == 0 ? nx : axis == 1 ? ny : nz; }

	public int index(int x, int y, int z) { return (y * nz + z) * nx + x; }

	/**
	 * Adds one shape box to the cell at ship coordinates (sx, sy, sz) (0-based within the bounds, no padding). Box coordinates are
	 * within the cell, 0..1; they are clamped and widened to whole 1/16 units (a box never ends up empty).
	 */
	public void addBox(int sx, int sy, int sz, double x0, double y0, double z0, double x1, double y1, double z1) {
		int c = index(sx + 1, sy + 1, sz + 1);
		int ax0 = floor16(x0), ay0 = floor16(y0), az0 = floor16(z0);
		int ax1 = Math.max(ax0 + 1, ceil16(x1)), ay1 = Math.max(ay0 + 1, ceil16(y1)), az1 = Math.max(az0 + 1, ceil16(z1));
		ax1 = Math.min(UNITS, ax1); ay1 = Math.min(UNITS, ay1); az1 = Math.min(UNITS, az1);
		ax0 = Math.min(ax0, ax1 - 1); ay0 = Math.min(ay0, ay1 - 1); az0 = Math.min(az0, az1 - 1);
		if (occupied[c] == 0) {
			occupied[c] = 1;
			set(c, 0, ax0, ax1); set(c, 1, ay0, ay1); set(c, 2, az0, az1);
		} else {
			union(c, 0, ax0, ax1); union(c, 1, ay0, ay1); union(c, 2, az0, az1);
		}
	}

	/** The whole cell occupied (a block whose shape could not be read but blocks motion). */
	public void addFull(int sx, int sy, int sz) {
		addBox(sx, sy, sz, 0, 0, 0, 1, 1, 1);
	}

	public boolean occupied(int cell) { return occupied[cell] != 0; }

	/** Start of the cell's occupied interval on {@code axis}, in blocks within the cell (0..1). */
	public float lo(int cell, int axis) { return lo[cell * 3 + axis] / (float) UNITS; }

	public float hi(int cell, int axis) { return hi[cell * 3 + axis] / (float) UNITS; }

	/** Share of the cell's face across {@code axis} its box covers, in 1/256 of the face; 0 for an empty cell. */
	int faceCover(int cell, int axis) {
		if (occupied[cell] == 0) return 0;
		int b = (axis + 1) % 3, d = (axis + 2) % 3;
		return (hi[cell * 3 + b] - lo[cell * 3 + b]) * (hi[cell * 3 + d] - lo[cell * 3 + d]);
	}

	/** Content hash for the periodic re-scan: equal hashes mean the extraction would give the same result. */
	public long hash() {
		long h = 1469598103934665603L ^ ((long) nx << 40 ^ (long) ny << 20 ^ nz);
		for (int i = 0; i < occupied.length; i++) {
			if (occupied[i] == 0) continue;
			h = (h ^ i) * 1099511628211L;
			for (int k = 0; k < 3; k++) h = (h ^ (lo[i * 3 + k] << 5 | hi[i * 3 + k])) * 1099511628211L;
		}
		return h;
	}

	private void set(int c, int axis, int a, int b) {
		lo[c * 3 + axis] = (byte) a;
		hi[c * 3 + axis] = (byte) b;
	}

	private void union(int c, int axis, int a, int b) {
		if (a < lo[c * 3 + axis]) lo[c * 3 + axis] = (byte) a;
		if (b > hi[c * 3 + axis]) hi[c * 3 + axis] = (byte) b;
	}

	private static int floor16(double v) {
		return Math.max(0, Math.min(UNITS - 1, (int) Math.floor(v * UNITS + 1e-6)));
	}

	private static int ceil16(double v) {
		return Math.max(1, Math.min(UNITS, (int) Math.ceil(v * UNITS - 1e-6)));
	}
}
