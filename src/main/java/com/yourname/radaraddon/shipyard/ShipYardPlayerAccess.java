package com.yourname.radaraddon.shipyard;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 普通玩家能否用 {@code /myship} 与船坞 GUI。OP（权限≥2）始终可。
 * 独立顶层类，禁止内部类型。
 */
public final class ShipYardPlayerAccess {

	public static final String DENY = "§c管理员已关闭普通玩家的 /myship 与船坞界面";

	private ShipYardPlayerAccess() {}

	public static boolean mayUse(ServerPlayer player) {
		if (player == null) return false;
		if (player.hasPermissions(2)) return true;
		try {
			return ShipYardSavedData.get(player.server).allowPlayerMyship;
		} catch (Throwable t) {
			return true;
		}
	}

	public static boolean isAllowed(MinecraftServer server) {
		if (server == null) return true;
		try {
			return ShipYardSavedData.get(server).allowPlayerMyship;
		} catch (Throwable t) {
			return true;
		}
	}

	public static boolean setAllowed(MinecraftServer server, boolean on) {
		ShipYardSavedData d = ShipYardSavedData.get(server);
		d.allowPlayerMyship = on;
		d.setDirty();
		return d.allowPlayerMyship;
	}

	public static boolean toggle(MinecraftServer server) {
		return setAllowed(server, !isAllowed(server));
	}
}
