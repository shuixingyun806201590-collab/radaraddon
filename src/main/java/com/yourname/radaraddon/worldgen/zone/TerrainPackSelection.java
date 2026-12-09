package com.yourname.radaraddon.worldgen.zone;

import net.minecraft.world.level.DataPackConfig;

/** Minecraft adapter for the pure selection policy; called before registry/world generation loading. */
public final class TerrainPackSelection {
	private TerrainPackSelection() {}

	public static DataPackConfig configure(DataPackConfig original, boolean safeMode) {
		TerrainPackPolicy next = TerrainPackPolicy.select(original.getEnabled(), original.getDisabled(),
				System.getProperty(TerrainPackPolicy.SWITCH), safeMode);
		if (original.getEnabled().equals(next.enabled()) && original.getDisabled().equals(next.disabled())) return original;
		return new DataPackConfig(next.enabled(), next.disabled());
	}
}
