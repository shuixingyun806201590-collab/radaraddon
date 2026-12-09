package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;

/**
 * TERR-2: the continent guide of the running server, set once at server start before any chunk is generated
 * ({@link ContinentTerrainEvents}) and held in a volatile field; density functions and features read it while computing. No
 * guide (pack off, no zone) = every TERR-2 role falls back to TERR-1 / vanilla.
 */
public final class ContinentTerrain {
	private static volatile ContinentGuide guide;

	private ContinentTerrain() {}

	public static ContinentGuide guide() {
		TerrainWorldSnapshot bound = TerrainWorldSnapshot.bound();
		return bound == null ? guide : bound.guide();
	}

	public static void set(ContinentGuide g) {
		guide = g;
	}
}

