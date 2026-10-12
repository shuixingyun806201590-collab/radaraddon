package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 玩家视距加载圈。光电贴到这圈就退 GUI，避免下一块未生成环卡死画面。
 * 顶层类，禁止做成内部类。
 */
public final class WingmanLoadEdge {

	private WingmanLoadEdge() {}

	@Nullable
	public static Vec3 worldOf(Level level, double x, double y, double z) {
		if (!Double.isFinite(x) || !Double.isFinite(z)) return null;
		if (!Double.isFinite(y)) y = 64.0;
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return new Vec3(x, y, z);
		}
		try {
			Object ship = VS2ReflectionHelper.getShipManagingPos(level, BlockPos.containing(x, y, z));
			if (ship != null) {
				Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, x, y, z);
				if (w != null && Double.isFinite(w.x) && Double.isFinite(w.z)) {
					return w;
				}
			}
		} catch (Throwable ignored) {
		}
		return new Vec3(x, y, z);
	}

	@Nullable
	public static Vec3 worldOf(Entity e) {
		if (e == null) return null;
		return worldOf(e.level(), e.getX(), e.getY(), e.getZ());
	}

	public static int chebyshevChunks(Vec3 a, Vec3 b) {
		if (a == null || b == null) return 0;
		int acx = Mth.floor(a.x) >> 4;
		int acz = Mth.floor(a.z) >> 4;
		int bcx = Mth.floor(b.x) >> 4;
		int bcz = Mth.floor(b.z) >> 4;
		return Math.max(Math.abs(acx - bcx), Math.abs(acz - bcz));
	}

	/**
	 * 飞机已贴到玩家视距外圈（再往前就是未生成环）。
	 * 提前 2 格退出，避免 Embeddium 去编那一圈。
	 */
	public static boolean atViewEdge(@Nullable Vec3 playerWorld, @Nullable Vec3 aircraftWorld, int viewChunks) {
		if (playerWorld == null || aircraftWorld == null) return false;
		int view = Math.max(2, viewChunks);
		return chebyshevChunks(playerWorld, aircraftWorld) >= view - 2;
	}
}
