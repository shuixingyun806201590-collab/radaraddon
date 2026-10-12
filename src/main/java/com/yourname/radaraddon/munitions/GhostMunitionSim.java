package com.yourname.radaraddon.munitions;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * 幽灵弹道已停用：远距飞行改回 {@link com.yourname.radaraddon.WeaponFlightChunkSupport} 区块票。
 * 保留符号，避免其它类编译失败。
 */
public final class GhostMunitionSim {

	public static final String NBT_OUT = "radaraddon_ghost_out";
	public static final String NBT_IN = "radaraddon_ghost_in";

	private GhostMunitionSim() {}

	public static boolean isActive(UUID id) {
		return false;
	}

	public static void clearDimension(ResourceKey<Level> dim) {}

	public static boolean isEligible(Entity e) {
		return false;
	}
}
