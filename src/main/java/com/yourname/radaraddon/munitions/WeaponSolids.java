package com.yourname.radaraddon.munitions;

import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 含水的实心方块仍然挡住武器。只有空气和纯水、岩浆可以穿过去。
 */
public final class WeaponSolids {

	private WeaponSolids() {}

	public static boolean passesThrough(BlockState state) {
		if (state == null || state.isAir()) {
			return true;
		}
		return state.getBlock() instanceof LiquidBlock;
	}
}
