package com.yourname.radaraddon.dhground;

/**
 * PL-024 B: the rough ground of one square of land, 128 blocks a side, as the server works it out for a client that
 * draws it far ahead of a fast aircraft: a height every CELL blocks and the biome there. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * Heights are kept for one row of cells more on every side than the tile has: a cell is drawn down to the lowest of
 * the four next to it, so that a slope shows no gaps, and the cells at the edge need their neighbours of the next tile
 * for that.
 */
public final class DhGroundTile {
	/** Blocks a side, blocks a cell, cells a side, heights a side. */
	public static final int SIZE = 128, CELL = 16, N = SIZE / CELL, LATTICE = N + 2;
	/** A height that says: no ground here (nothing solid at the bottom of the world: the void, or under a floating island). Such a cell is not drawn. */
	public static final short NONE = Short.MIN_VALUE;
	public final int tx, tz;
	/** The world's sea level and its lowest y. */
	public final short sea, floor;
	/** LATTICE x LATTICE, see {@link #at}: the highest solid y of the bare ground in the middle of the cell. */
	public final short[] heights;
	/** N x N: the biome's number in the world's registry (the same on both ends), -1 where unknown. */
	public final short[] biomes;

	public DhGroundTile(int tx, int tz, short sea, short floor, short[] heights, short[] biomes) {
		if (heights.length != LATTICE * LATTICE || biomes.length != N * N) throw new IllegalArgumentException("rough ground tile " + heights.length + " " + biomes.length);
		this.tx = tx;
		this.tz = tz;
		this.sea = sea;
		this.floor = floor;
		this.heights = heights;
		this.biomes = biomes;
	}

	public static long key(int tx, int tz) {
		return ((long) tx & 0xFFFFFFFFL) << 32 | ((long) tz & 0xFFFFFFFFL);
	}

	public static int keyX(long key) {
		return (int) (key >> 32);
	}

	public static int keyZ(long key) {
		return (int) key;
	}

	public long key() {
		return key(tx, tz);
	}

	/** Where the height of cell (i, j) is kept; i and j from -1 to N. */
	public static int at(int i, int j) {
		return (i + 1) * LATTICE + j + 1;
	}

	/** The middle of cell i of tile t, along either axis (blocks). */
	public static int middle(int t, int i) {
		return t * SIZE + i * CELL + CELL / 2;
	}

	public int height(int i, int j) {
		return heights[at(i, j)];
	}

	/** Is there ground in cell (i, j)? */
	public boolean has(int i, int j) {
		return heights[at(i, j)] != NONE;
	}

	/** How far down cell (i, j) is drawn: under the lowest of the four next to it and under itself. (One next to it that has no ground says nothing: the cell is not drawn down into the void for it.) */
	public int foot(int i, int j) {
		int low = height(i, j);
		if (has(i - 1, j)) low = Math.min(low, height(i - 1, j));
		if (has(i + 1, j)) low = Math.min(low, height(i + 1, j));
		if (has(i, j - 1)) low = Math.min(low, height(i, j - 1));
		if (has(i, j + 1)) low = Math.min(low, height(i, j + 1));
		return Math.max(floor, low - 2);
	}

	/** Has no cell of it any ground? */
	public boolean empty() {
		for (int i = 0; i < N; i++) for (int j = 0; j < N; j++) if (has(i, j)) return false;
		return true;
	}

	public int biome(int i, int j) {
		return biomes[i * N + j];
	}
}
