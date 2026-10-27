package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.ship.nav.ShipDepthSource;
import net.minecraft.server.level.ServerLevel;

/**
 * The SH-NAV chart's terrain source for one world (SH-1): the top solid block under a column from ShipDepth (loaded OCEAN_FLOOR heightmap,
 * else the world generator within ShipDepth's per-tick probe allowance; NaN = unknown, the chart blocks it and asks again later).
 * Top-level class.
 */
final class ShipDepthChart implements ShipDepthSource {
	private final ServerLevel level;

	ShipDepthChart(ServerLevel level) {
		this.level = level;
	}

	@Override
	public double floorY(int x, int z) {
		double free = ShipDepth.floorY(level, x, z);
		return Double.isNaN(free) ? Double.NaN : free - 1;
	}
}
