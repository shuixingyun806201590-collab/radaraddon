package com.yourname.radaraddon.airc;

/**
 * AIRC: the solid cells of one hull as a bitmap. Grid cell (0,0,0) is the block (ox,oy,oz) of whoever built it (the shipyard block
 * position); {@link #ofBounds} leaves {@link #PAD} free cells on every side, which the segmenter's probe needs to go round the hull.
 * A cell is "solid" when its block is watertight (decided by the game side, not here). Top-level, no Minecraft types.
 */
public final class AircGrid {
	/** One more than the segmenter's probe radius. */
	public static final int PAD = 3;
	public final int nx, ny, nz, ox, oy, oz;
	private final long[] bits;

	public AircGrid(int nx, int ny, int nz, int ox, int oy, int oz) {
		if (nx <= 0 || ny <= 0 || nz <= 0 || (long) nx * ny * nz > Integer.MAX_VALUE - 64) {
			throw new IllegalArgumentException("grid " + nx + "x" + ny + "x" + nz);
		}
		this.nx = nx;
		this.ny = ny;
		this.nz = nz;
		this.ox = ox;
		this.oy = oy;
		this.oz = oz;
		this.bits = new long[(nx * ny * nz + 63) >>> 6];
	}

	/** A grid for the blocks {@code [minX..maxX] x [minY..maxY] x [minZ..maxZ]} (inclusive) with the padding. */
	public static AircGrid ofBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		return new AircGrid(maxX - minX + 1 + 2 * PAD, maxY - minY + 1 + 2 * PAD, maxZ - minZ + 1 + 2 * PAD, minX - PAD, minY - PAD, minZ - PAD);
	}

	public int cells() {
		return nx * ny * nz;
	}

	public int index(int x, int y, int z) {
		return x + nx * (z + nz * y);
	}

	public boolean inside(int x, int y, int z) {
		return x >= 0 && x < nx && y >= 0 && y < ny && z >= 0 && z < nz;
	}

	/** Solid at grid coordinates; outside the grid nothing is solid. */
	public boolean solid(int x, int y, int z) {
		return inside(x, y, z) && solidAt(index(x, y, z));
	}

	public boolean solidAt(int index) {
		return (bits[index >>> 6] & (1L << (index & 63))) != 0;
	}

	public void set(int x, int y, int z, boolean solid) {
		if (!inside(x, y, z)) throw new IndexOutOfBoundsException(x + "," + y + "," + z);
		int i = index(x, y, z);
		if (solid) bits[i >>> 6] |= 1L << (i & 63);
		else bits[i >>> 6] &= ~(1L << (i & 63));
	}

	/** Solid at block coordinates (the builder's), for callers that think in shipyard positions. */
	public void setBlock(int bx, int by, int bz, boolean solid) {
		set(bx - ox, by - oy, bz - oz, solid);
	}

	public int solidCount() {
		int c = 0;
		for (long w : bits) c += Long.bitCount(w);
		return c;
	}

	public AircGrid copy() {
		AircGrid g = new AircGrid(nx, ny, nz, ox, oy, oz);
		System.arraycopy(bits, 0, g.bits, 0, bits.length);
		return g;
	}
}
