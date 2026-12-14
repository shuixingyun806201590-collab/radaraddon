package com.yourname.radaraddon.ai.ground.nav;

/**
 * Terrain source of the ground navigation (PL-007 section 6, owned by GV-2). Two implementations: the game one reads only loaded chunks
 * (heightmap plus a few block reads per column; an unloaded chunk answers UNKNOWN / NaN; FakeLevel is rejected before it gets here) and
 * the synthetic one of the offline harness. Every method is a pure read; the map ({@link GroundNavMap}) counts calls against the budget
 * and caches per chunk, so implementations need no cache of their own.
 * <p>Coordinates are block columns (floor of the world x / z). {@code height} is the Y the tracks rest on: the top of the highest
 * motion-blocking block, or the floor under water; NaN when unknown.
 */
public interface GroundTerrain {
	/** Y of the surface the tracks rest on at column (x, z) (floor under water); NaN when the column is not loaded / unknown. */
	double height(int x, int z);

	/** One of the {@link GroundCell} classes for the column. */
	int cellClass(int x, int z);

	/** Campaign road mask only. Paving in a yard or on a bridge does not grant fast travel. */
	default boolean cruiseRoad(int x, int z) { return false; }

	/**
	 * Blocks of water above {@link #height} (0 when dry) for {@link GroundCell#WATER}; for {@link GroundCell#CRUSH} the approach speed (m/s)
	 * the tracks need to crush the column (GV-13); otherwise not meaningful.
	 */
	double waterDepth(int x, int z);

	/**
	 * Change counter of the chunk (cx, cz) = (x >> 4, z >> 4): any value that differs from the one seen when the chunk was sampled makes the
	 * map resample it. An unloaded chunk may return any constant.
	 */
	int version(int cx, int cz);
}
