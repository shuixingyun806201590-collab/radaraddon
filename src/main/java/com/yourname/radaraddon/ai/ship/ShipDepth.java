package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.campaign.CampaignTerrain;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.Map;

/**
 * Water depth for the ship AI (SH-1): sea level minus the first free y above the sea floor, from the loaded heightmap
 * (CampaignTerrain.seaFloor: OCEAN_FLOOR) or, off the loaded chunks, the world generator (OCEAN_FLOOR_WG: natural terrain, no player
 * building). Generator answers are kept per CELL-block cell for good (noise heights never change); at most PROBES_PER_TICK new probes a
 * tick over every ship, the rest answer NaN (unknown) and are asked again later. Server thread. Top-level class.
 */
public final class ShipDepth {
	/** xgetl's draft (m): the least depth a hull may sail over (CampaignTerrain.SHIP_DEPTH 12 is what a spawn point needs). */
	public static final int DRAFT = 8;
	static final int CELL = 8, PROBES_PER_TICK = 24, CACHE_MAX = 100_000;
	private static final Map<Long, Double> GEN = new HashMap<>();
	private static long tick = -1;
	private static int probes;

	private ShipDepth() {
	}

	/** Depth (m) of the water at (x, z): NaN when unknown (not loaded and over this tick's probe budget). */
	public static double depth(ServerLevel l, double x, double z) {
		double floor = floorY(l, (int) Math.floor(x), (int) Math.floor(z));
		return Double.isNaN(floor) ? Double.NaN : l.getSeaLevel() - floor;
	}

	/** First free y above the floor at the column (the ShipDepthSource of SH-NAV is this minus one), NaN when unknown. */
	public static double floorY(ServerLevel l, int x, int z) {
		double loaded = CampaignTerrain.seaFloor(l, x, z, false);
		if (!Double.isNaN(loaded)) return loaded;
		long key = (((long) Math.floorDiv(x, CELL)) << 32) ^ (Math.floorDiv(z, CELL) & 0xffffffffL);
		Double hit = GEN.get(key);
		if (hit != null) return hit;
		long now = l.getGameTime();
		if (now != tick) {
			tick = now;
			probes = 0;
		}
		if (probes >= PROBES_PER_TICK) return Double.NaN;
		probes++;
		double h = CampaignTerrain.seaFloor(l, Math.floorDiv(x, CELL) * CELL + CELL / 2, Math.floorDiv(z, CELL) * CELL + CELL / 2, true);
		if (GEN.size() > CACHE_MAX) GEN.clear();
		GEN.put(key, h);
		return h;
	}

	public static void clear() {
		GEN.clear();
	}
}
