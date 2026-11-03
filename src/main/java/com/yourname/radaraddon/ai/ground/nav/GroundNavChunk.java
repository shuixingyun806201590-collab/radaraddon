package com.yourname.radaraddon.ai.ground.nav;

/**
 * One 16 x 16 chunk of the {@link GroundNavMap}, three layers built lazily and separately so a change invalidates as little as possible:
 * <ol>
 * <li>raw: height, class and water depth per column, sampled from the {@link GroundTerrain} 256 queries at a time under the budget;
 * resampled when the terrain's version changes or the near-field refresh asks; a resample that changes anything bumps {@code rawSerial}
 * and dirties the derived layer of this chunk and its eight neighbours;</li>
 * <li>derived: per cell the smoothed gradient (tan x 64, ±2 cell window), the chamfer clearance to the nearest blocked cell in eighths of a
 * cell (capped at 8 cells; needs the raw layer of the eight neighbours for the halo), and the blocked flag (hard class, deep water, cliff,
 * too steep, unknown) folded into clearance 0;</li>
 * <li>graph: the entrance nodes on the four borders (shared with the neighbour chunk: midpoints of runs of mutually passable border
 * pairs, plus the ends of long runs), the connected component of each entrance (flood fill over the cells with the hull's clearance)
 * and the intra-chunk cost between entrances: by default the edge cost sampled along the straight line between them within a component
 * (Euclidean x mean cost x 1.3 when the line is blocked, +inf across components), which keeps the abstract level build-free and fast on
 * large maps; optionally ({@link GroundNavMap#exactIntra}) one Dijkstra per entrance, run lazily the first time the abstract search
 * expands that entrance.</li>
 * </ol>
 * About 2.3 KB per chunk plus the graph (E² floats). Penalties (stuck feedback) live in the map; {@code penaltyUntil} lets a chunk say
 * quickly that none touches it.
 */
final class GroundNavChunk {
	static final int SIZE = 16, CELLS = 256;
	final int cx, cz;
	final long key;
	final float[] h = new float[CELLS];
	final byte[] cls = new byte[CELLS];
	/** Water depth in quarter blocks (0..63); GV-13: for CRUSH cells the needed approach speed in quarter m/s. */
	final byte[] depth = new byte[CELLS];
	/** GV-13: CRUSH cells in the raw layer (the local layer skips its crush check where there are none). */
	int crushCells;
	int rawCursor;
	boolean rawDone;
	int rawVersion = Integer.MIN_VALUE, rawSerial;
	long rawTick = -1, versionTick = -1;
	/** True when every column of the chunk is unknown (an unloaded chunk): resampled more often. */
	boolean allUnknown;
	final byte[] clear8 = new byte[CELLS];
	final byte[] gradX = new byte[CELLS];
	final byte[] gradZ = new byte[CELLS];
	/** Derived flags: bit 0 = road cell bordering a non-road cell (costs a little more, so paths run inside the road, not on its edge). */
	final byte[] flags = new byte[CELLS];
	boolean derivedDone, derivedDirty = true;
	int derivedSerial;
	boolean graphDone, graphDirty = true;
	int entCount;
	/** Entrance cells (local index) and sides (0 = +x, 1 = -x, 2 = +z, 3 = -z). */
	int[] entCell = new int[0], entSide = new int[0];
	/** Directed intra-chunk costs, entCount x entCount, +inf when disconnected; a row is filled lazily when its entrance is expanded. */
	float[] intra = new float[0];
	boolean[] rowDone = new boolean[0];
	/** Connected component (by clearance) of each entrance cell, and the mean cost factor of the chunk's passable cells. */
	int[] entComp = new int[0];
	float meanCost = 1f;
	long lastUse, lastUseTick = -1, penaltyUntil = -1;

	GroundNavChunk(int cx, int cz) {
		this.cx = cx;
		this.cz = cz;
		this.key = GroundNavMath.chunkKey(cx, cz);
	}

	static int index(int lx, int lz) {
		return (lz << 4) | lx;
	}

	/** Index of the entrance on {@code side} at local cell {@code cell}, or -1. */
	int entrance(int side, int cell) {
		for (int i = 0; i < entCount; i++) if (entSide[i] == side && entCell[i] == cell) return i;
		return -1;
	}

	long bytes() {
		return 256L * (4 + 1 + 1 + 1 + 1 + 1) + entCell.length * 8L + intra.length * 4L + 96;
	}
}
