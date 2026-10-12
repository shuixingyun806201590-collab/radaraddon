package com.yourname.radaraddon.ai;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 低空不许压机头。转弯先爬到地形和海面之上，到了高度就平飞，不再为了掉头往下扎。
 * 顶层类，勿写内部类型。
 */
public final class AiAltitude {

	public static final double LOW = 36.0;
	public static final double PERCH = 52.0;

	private AiAltitude() {}

	public static double floorAhead(ServerLevel sl, double x, double z, double hx, double hz, double nx, double nz) {
		double floor = BvrAirSteer.floorY(sl, x, z, hx, hz);
		double nose = BvrAirSteer.floorY(sl, x, z, nx, nz);
		if (nose > floor) floor = nose;
		int[] dist = {96, 160, 240};
		double[] ang = {-28.0, 0.0, 28.0};
		for (int i = 0; i < ang.length; i++) {
			double a = Math.toRadians(ang[i]);
			double c = Math.cos(a);
			double s = Math.sin(a);
			double rx = hx * c - hz * s;
			double rz = hx * s + hz * c;
			for (int d : dist) {
				int h = com.yourname.radaraddon.radar.RadarTerrainLos.sampleLoadedHeight(
						sl, x + rx * d, z + rz * d, (int) BvrAirSteer.SEA);
				if (h == Integer.MIN_VALUE) continue;
				double pad = Math.max(BvrAirSteer.SEA + BvrAirSteer.SEA_CLEAR, h + BvrAirSteer.TERRAIN_PAD);
				if (pad > floor) floor = pad;
			}
		}
		if (floor < BvrAirSteer.MIN_FLOOR) floor = BvrAirSteer.MIN_FLOOR;
		return floor;
	}

	public static boolean low(ServerLevel sl, Vec3 own, Vec3 nose) {
		if (own == null) return false;
		double nx = 0.0;
		double nz = 1.0;
		if (nose != null) {
			double nh = Math.hypot(nose.x, nose.z);
			if (nh > 1.0e-4) {
				nx = nose.x / nh;
				nz = nose.z / nh;
			}
		}
		double floor = BvrAirSteer.floorY(sl, own.x, own.z, nx, nz);
		return own.y < floor + LOW;
	}

	/** 低空和转弯只允许抬头或平飞。太高才许一点点下降。 */
	public static double pitch(double ownY, double floor, double wantDy) {
		double dy = wantDy;
		if (ownY < floor + 24.0) dy = Math.max(dy, 0.50);
		else if (ownY < floor + PERCH) dy = Math.max(dy, 0.20);
		else if (ownY > floor + PERCH + 24.0) dy = 0.0;
		else if (dy < 0.0) dy = 0.0;
		if (ownY > 190.0 && wantDy < 0.0) dy = -0.06;
		if (dy > 0.62) dy = 0.62;
		if (ownY <= 190.0 && dy < 0.0) dy = 0.0;
		return dy;
	}
}
