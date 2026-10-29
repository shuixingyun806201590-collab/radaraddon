package com.yourname.radaraddon.ai.ship.core;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** One loaded ship AI core: its level, shipyard position and the hull it sits on (0 = not looked up yet). Top-level data class. */
public final class ShipCoreSpot {
	public final Level level;
	public final BlockPos pos;
	public long shipId;

	ShipCoreSpot(Level level, BlockPos pos) {
		this.level = level;
		this.pos = pos;
	}
}
