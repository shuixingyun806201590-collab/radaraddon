package com.yourname.radaraddon.bread.procedures;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * MCreator {@code checkGamemode}。必须独立顶层类，禁止 Procedure 匿名 {@code $1}。
 */
public final class McreatorGamemode {
	private McreatorGamemode() {}

	public static boolean isCreative(Entity ent) {
		return isType(ent, GameType.CREATIVE);
	}

	public static boolean isSpectator(Entity ent) {
		return isType(ent, GameType.SPECTATOR);
	}

	private static boolean isType(Entity ent, GameType type) {
		if (ent instanceof ServerPlayer sp) {
			return sp.gameMode.getGameModeForPlayer() == type;
		}
		if (FMLEnvironment.dist != Dist.CLIENT) return false;
		if (!(ent instanceof Player player) || !player.level().isClientSide()) return false;
		return type == GameType.CREATIVE
				? com.yourname.radaraddon.client.McreatorGamemodeClient.isCreative(player)
				: com.yourname.radaraddon.client.McreatorGamemodeClient.isSpectator(player);
	}
}
