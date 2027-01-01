package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.deadlystrike.FoxGuideLog;
import com.yourname.radaraddon.worldgen.continent.TrunkFlightEnvelope;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 战斗机地形智力：前视更远，未知当高障碍；栖高以上才许受控下降，贴海/贴地只许抬头。
 * 顶层类，勿写内部类型。
 */
public final class AiAltitude {

	public static final double LOW = 48.0;
	public static final double PERCH = 88.0;
	public static final double CEILING = 240.0;
	public static final double UNKNOWN_PAD = 56.0;
	private static final int[] LOOK_DIST = {48, 96, 180, 280, 420, 560};
	private static final double[] LOOK_ANG = {-48.0, -24.0, 0.0, 24.0, 48.0};
	private static long lastLog;

	private AiAltitude() {}

	public static double floorAhead(ServerLevel sl, double x, double z, double hx, double hz, double nx, double nz) {
		double floor = BvrAirSteer.floorY(sl, x, z, hx, hz);
		double nose = BvrAirSteer.floorY(sl, x, z, nx, nz);
		if (nose > floor) floor = nose;
        floor=Math.max(floor,com.yourname.radaraddon.worldgen.continent.WonderLayout.corridor(sl,x,z,hx,hz));
        if(hx*nx+hz*nz<.98)floor=Math.max(floor,com.yourname.radaraddon.worldgen.continent.WonderLayout.corridor(sl,x,z,nx,nz));
		int unknown = 0;
		int samples = 0;
		for (int i = 0; i < LOOK_ANG.length; i++) {
			double a = Math.toRadians(LOOK_ANG[i]);
			double c = Math.cos(a);
			double s = Math.sin(a);
			double rx = hx * c - hz * s;
			double rz = hx * s + hz * c;
			for (int d : LOOK_DIST) {
				samples++;
				int h = com.yourname.radaraddon.radar.RadarTerrainLos.sampleHintHeight(
						sl, x + rx * d, z + rz * d, (int) BvrAirSteer.SEA);
				if (h == Integer.MIN_VALUE) {
					unknown++;
					continue;
				}
				double pad = Math.max(BvrAirSteer.SEA + BvrAirSteer.SEA_CLEAR, h + BvrAirSteer.TERRAIN_PAD);
				if (pad > floor) floor = pad;
			}
		}
		if (unknown * 2 >= samples) {
			floor = Math.max(floor, BvrAirSteer.MIN_FLOOR + UNKNOWN_PAD);
		} else if (unknown > 0) {
			floor = Math.max(floor, floor + 12.0);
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
		// The sparse live-height samples can straddle a narrow tower at speed.
		int structure = TrunkFlightEnvelope.ahead(TrunkFlightEnvelope.net(sl), own.x, own.z, nx, nz, 224);
		floor = Math.max(floor, structure + 1 + BvrAirSteer.TERRAIN_PAD);
		return own.y < floor + LOW;
	}

	/** 贴地强爬；栖高带平飞；明显高于栖高才许受控下降，不再用 Y=190 封死。 */
	public static double pitch(double ownY, double floor, double wantDy) {
		double perch = floor + PERCH;
		double safe = perch + 20.0;
		double dy = wantDy;
		String gate = "hold";
		if (ownY < floor + 28.0) {
			dy = Math.max(dy, 0.58);
			gate = "emergency";
		} else if (ownY < perch) {
			dy = Math.max(dy, 0.28);
			gate = "climb";
		} else if (ownY > perch + 80.0 && wantDy < 0.0) {
			dy = Math.max(wantDy, -0.28);
			if (dy > -0.12) dy = -0.16;
			gate = "descend";
		} else if (wantDy < 0.0) {
			if (ownY > safe) {
				dy = Math.max(wantDy, -0.22);
				if (ownY + dy * 18.0 < safe) {
					dy = Math.max(-0.08, (safe - ownY) * 0.04);
				}
				gate = "ease";
			} else {
				dy = 0.0;
				gate = "perch";
			}
		}
		if (dy > 0.62) dy = 0.62;
		if (dy < -0.32) dy = -0.32;
		// #region agent log
		long now = System.currentTimeMillis();
		if (now - lastLog >= 1500L) {
			lastLog = now;
			FoxGuideLog.emit("H6", "AiAltitude.pitch", gate,
					"{\"y\":" + (int) ownY + ",\"floor\":" + (int) floor
							+ ",\"perch\":" + (int) perch + ",\"dy\":"
							+ (int) (dy * 100.0) + ",\"want\":" + (int) (wantDy * 100.0) + "}");
		}
		// #endregion
		return dy;
	}

	/** JDAM 高空巡航：贴地仍抬头，但不按战斗机栖高封顶。 */
	public static double pitchCruise(double ownY, double floor, double wantDy, double cruiseY) {
		double dy = wantDy;
		if (ownY < floor + 24.0) {
			dy = Math.max(dy, 0.50);
		} else if (ownY < floor + PERCH) {
			dy = Math.max(dy, 0.20);
		}
		if (ownY < cruiseY - 4.0 && dy < 0.28) {
			dy = 0.28;
		}
		if (ownY > cruiseY + 12.0 && dy > 0.0) {
			dy = Math.min(dy, -0.10);
		}
		if (dy > 0.62) {
			dy = 0.62;
		}
		if (dy < -0.35) {
			dy = -0.35;
		}
		return dy;
	}

	/** 鱼雷机允许压到海面以上约 8 格；只在快撞地时抬头。 */
	public static double pitchSea(double ownY, double floor, double wantDy) {
		double dy = wantDy;
		if (ownY < floor + 8.0) {
			dy = Math.max(dy, 0.50);
		} else if (ownY < floor + 12.0 && dy < 0.0) {
			dy = 0.0;
		}
		if (dy > 0.62) {
			dy = 0.62;
		}
		if (dy < -0.55) {
			dy = -0.55;
		}
		return dy;
	}
}
