package com.yourname.radaraddon.client.vapor;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * VAPOR-1 card §3.2 "在天上": the aircraft centre's height over the ground or water straight below (the client's motion-blocking
 * height map, which counts water), and its height over sea level. Reads only a chunk the client already has; a column that is
 * not loaded counts as airborne (+∞). Outside the overworld: no vapour.
 */
public final class VaporAltitude {
	private VaporAltitude() {}

	static void sample(ClientLevel level, double x, double y, double z, VaporAircraft a) {
		a.overworld = level.dimension() == Level.OVERWORLD;
		a.state.heightAboveSea = y - level.getSeaLevel();
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		if (!level.hasChunk(bx >> 4, bz >> 4)) {
			a.state.clearance = Double.POSITIVE_INFINITY;
			return;
		}
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
		a.state.clearance = y - ground;
	}
}
