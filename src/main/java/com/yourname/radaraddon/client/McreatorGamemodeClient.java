package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class McreatorGamemodeClient {
	private McreatorGamemodeClient() {}

	public static boolean isCreative(Player player) {
		return isType(player, GameType.CREATIVE);
	}

	public static boolean isSpectator(Player player) {
		return isType(player, GameType.SPECTATOR);
	}

	private static boolean isType(Player player, GameType type) {
		var conn = Minecraft.getInstance().getConnection();
		if (conn == null) return false;
		var info = conn.getPlayerInfo(player.getGameProfile().getId());
		return info != null && info.getGameMode() == type;
	}
}
