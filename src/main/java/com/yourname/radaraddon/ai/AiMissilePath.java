package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.radar.RadarTerrainLos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 中段必须离开海面大约 8 格，末段才允许降到船上。插进山或中途扎进水里不发射。
 * 顶层类，只读已加载高度。
 */
public final class AiMissilePath {

	private AiMissilePath() {}

	public static boolean clear(ServerLevel sl, Vec3 from, Vec3 to) {
		if (sl == null || from == null || to == null) return false;
		double dx = to.x - from.x;
		double dy = to.y - from.y;
		double dz = to.z - from.z;
		double horiz = Math.hypot(dx, dz);
		if (horiz < 24.0) return true;
		if (horiz > 1600.0) return false;
		int sea = RadarSeaMask.seaLevel(sl, from);
		int steps = Mth.clamp((int) (horiz / 16.0), 8, 64);
		double low = Double.MAX_VALUE;
		for (int i = 1; i < steps; i++) {
			double t = i / (double) steps;
			if (t > 0.92) break;
			double x = from.x + dx * t;
			double z = from.z + dz * t;
			double rayY = from.y + dy * t;
			int ground = RadarTerrainLos.sampleLoadedHeight(sl, x, z, sea);
			if (ground == Integer.MIN_VALUE) ground = sea;
			if (ground > sea + 1 && rayY < ground + 8.0) return false;
			if (rayY < sea) return false;
			if (t < 0.72 && rayY - sea < low) low = rayY - sea;
		}
		return low >= 8.0;
	}

	/** 空空弹远了贴着海面飞就会扎进水里。近了才允许降到吃水线。 */
	public static Vec3 aboveSea(ServerLevel sl, Vec3 from, Vec3 aim) {
		if (sl == null || aim == null) return aim;
		int sea = RadarSeaMask.seaLevel(sl, aim);
		double horiz = 999.0;
		if (from != null) horiz = Math.hypot(aim.x - from.x, aim.z - from.z);
		if (horiz > 90.0 && aim.y < sea + 8.0) return new Vec3(aim.x, sea + 8.0, aim.z);
		if (aim.y < sea + 1.5) return new Vec3(aim.x, sea + 1.5, aim.z);
		return aim;
	}
}
