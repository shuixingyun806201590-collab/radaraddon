package com.yourname.radaraddon.worldgen.zone;

/**
 * TERR-1: the zone the terrain pack follows, for the running server — the signed distance table of ZONE-1's zone
 * ({@code CampaignZoneSpec.current()}, file {@code data/radaraddon_zone.json}), built once at server start before any chunk is
 * generated ({@link ZoneTerrainEvents}) and held in a volatile field; density functions and surface rules read it while
 * computing, never at construction (they are built before the world loads). No zone = no table: everything returns vanilla.
 */
public final class ZoneTerrain {
	private static volatile ZoneDistanceTable table;

	private ZoneTerrain() {}

	public static ZoneDistanceTable table() {
		TerrainWorldSnapshot bound = TerrainWorldSnapshot.bound();
		return bound == null ? table : bound.table();
	}

	/** TERR-0 name kept for {@code zone_blend}. */
	public static ZoneDistanceTable current() {
		return table();
	}

	public static void set(ZoneDistanceTable t) {
		table = t;
	}

	/** Surface rule test ({@code in_zone}): inside the zone border (signed distance below 0). */
	public static boolean inZone(int x, int z) {
		ZoneDistanceTable t = table();
		return t != null && t.distance(x, z) < 0.0;
	}
}

