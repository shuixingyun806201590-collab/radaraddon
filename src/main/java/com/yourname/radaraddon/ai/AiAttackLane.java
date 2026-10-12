package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.radar.RadarTerrainLos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 直视线被山挡住时，在左右偏转和爬升里挑通视最好的一条。
 * 顶层类，勿写内部类型。
 */
public final class AiAttackLane {

	public final int deg;
	public final boolean climb;
	public final boolean blocked;

	private AiAttackLane(int deg, boolean climb, boolean blocked) {
		this.deg = deg;
		this.climb = climb;
		this.blocked = blocked;
	}

	public static AiAttackLane clear() {
		return new AiAttackLane(0, false, false);
	}

	/** 自己相对目标的方位，用来判断有没有换到另一个钟点。 */
	public static double bearing(double x, double z, double tx, double tz) {
		return Math.atan2(z - tz, x - tx);
	}

	public static boolean swung(double from, double now) {
		double d = Math.atan2(Math.sin(now - from), Math.cos(now - from));
		return Math.abs(d) >= Math.toRadians(70.0);
	}

	public static AiAttackLane choose(ServerLevel sl, Vec3 from, Vec3 to) {
		if (sl == null || from == null || to == null) return clear();
		if (AiMissilePath.clear(sl, from, to)) return clear();
		double dx = to.x - from.x;
		double dz = to.z - from.z;
		double horiz = Math.hypot(dx, dz);
		if (horiz < 24.0) return clear();
		double bx = dx / horiz;
		double bz = dz / horiz;
		double reach = horiz * 0.35;
		if (reach < 80.0) reach = 80.0;
		if (reach > 220.0) reach = 220.0;
		int[] degs = {25, -25, 50, -50, 0};
		int bestScore = -1;
		int bestDeg = 25;
		boolean bestClimb = true;
		for (int i = 0; i < degs.length; i++) {
			boolean climb = i == 4;
			double rad = Math.toRadians(degs[i]);
			double c = Math.cos(rad);
			double s = Math.sin(rad);
			double rx = bx * c - bz * s;
			double rz = bx * s + bz * c;
			double y = from.y + (climb ? 56.0 : 12.0);
			Vec3 sample = new Vec3(from.x + rx * reach, y, from.z + rz * reach);
			boolean open = AiMissilePath.clear(sl, sample, to);
			float clarity = RadarTerrainLos.clarity(sl, sample, to);
			int score = (open ? 1000 : 0) + (int) (clarity * 100.0f);
			if (score > bestScore) {
				bestScore = score;
				bestDeg = degs[i];
				bestClimb = climb || !open;
			}
		}
		return new AiAttackLane(bestDeg, bestClimb, true);
	}
}
