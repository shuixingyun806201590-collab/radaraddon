package com.yourname.radaraddon.ai.ship.core;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** One loaded ship AI core: its level, shipyard position and the hull it sits on (0 = not looked up yet). Top-level data class. */
final class ShipCoreSpot {
	final Level level;
	final BlockPos pos;
	long shipId;

	ShipCoreSpot(Level level, BlockPos pos) {
		this.level = level;
		this.pos = pos;
	}
}
