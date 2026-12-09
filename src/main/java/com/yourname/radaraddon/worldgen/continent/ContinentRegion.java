package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;

/** Shared extent of the regional continent. Signed distance is positive outside the campaign polygon. */
public final class ContinentRegion {
	public static final double INNER = 64.0;
	public static final double OUTER = 240.0;

	private ContinentRegion() {}

	/** Original TERR-2 through the first 64 outside blocks, original world from 240 blocks, smooth between. */
	public static double weight(double distance) {
		if (distance <= INNER) return 1.0;
		if (!(distance < OUTER)) return 0.0;
		double t = (OUTER - distance) / (OUTER - INNER);
		return t * t * (3.0 - 2.0 * t);
	}

	/** Uses the calling worker's bound snapshot when one exists, as do the existing terrain fields. */
	public static double weightAt(double x, double z) {
		ZoneDistanceTable table = ZoneTerrain.table();
		return table == null ? 0.0 : weight(table.distance(x, z));
	}

	public static boolean full(double x, double z) {
		ZoneDistanceTable table = ZoneTerrain.table();
		return table != null && table.distance(x, z) <= INNER;
	}

	public static boolean affected(double x, double z) {
		ZoneDistanceTable table = ZoneTerrain.table();
		return table != null && table.distance(x, z) < OUTER;
	}
}
