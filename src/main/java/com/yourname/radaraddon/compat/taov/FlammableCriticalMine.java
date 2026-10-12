package com.yourname.radaraddon.compat.taov;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * TAOV 把 {@code taov_core:flammable_critical_area} 的硬度写成 900，生存玩家挖不动。
 */
public final class FlammableCriticalMine {

	public static final float DESTROY_SPEED = 1.5f;
	private static final ResourceLocation ID = new ResourceLocation("taov_core", "flammable_critical_area");

	private static Block cached;
	private static boolean ready;

	private FlammableCriticalMine() {}

	public static boolean matches(BlockState state) {
		if (state == null) return false;
		Block want = block();
		return want != null && state.getBlock() == want;
	}

	private static Block block() {
		if (ready) return cached;
		if (!ForgeRegistries.BLOCKS.containsKey(ID)) return null;
		ready = true;
		Block found = ForgeRegistries.BLOCKS.getValue(ID);
		cached = found == null || found == Blocks.AIR ? null : found;
		return cached;
	}
}
