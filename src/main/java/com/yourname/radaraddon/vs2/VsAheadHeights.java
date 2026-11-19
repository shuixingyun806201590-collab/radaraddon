package com.yourname.radaraddon.vs2;

import net.minecraft.world.level.LevelHeightAccessor;

/** VSPEED-2, {@link VsAheadProxy}: a slice of a world's height, for a chunk of our own that is to be filled for that slice only. */
public final class VsAheadHeights implements LevelHeightAccessor {
	private final int min, height;

	public VsAheadHeights(int min, int height) {
		this.min = min;
		this.height = height;
	}

	@Override
	public int getHeight() {
		return height;
	}

	@Override
	public int getMinBuildHeight() {
		return min;
	}
}
