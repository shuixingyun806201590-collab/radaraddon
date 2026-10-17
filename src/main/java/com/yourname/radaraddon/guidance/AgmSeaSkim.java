package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.radar.RadarTerrainLos;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * AGM-1 中段贴海/贴地约 5 格，近了再俯冲进船。
 * 顶层类，禁止做成 EventBus / 制导 tick 内部类型。
 */
public final class AgmSeaSkim {

	public static final double CLEAR = 5.0;
	public static final double TERMINAL_HORIZ = 140.0;
	public static final String PHASE = "SEA_SKIMMING";

	private AgmSeaSkim() {
	}

	public static boolean wants(Entity missile) {
		if (missile == null) {
			return false;
		}
		String n = missile.getClass().getName();
		if (AgmFamily.topAttack(n)) {
			return false;
		}
		if (AgmFamily.seaSkim(n)) {
			return true;
		}
		return missile.getPersistentData().getString("flight_phase").contains(PHASE);
	}

	public static void stamp(Entity missile, Level level) {
		if (missile == null) {
			return;
		}
		CompoundTag nbt = missile.getPersistentData();
		nbt.putString("flight_phase", PHASE);
		nbt.putDouble("skim_agl", CLEAR);
		int sea = 63;
		if (level != null) {
			sea = RadarSeaMask.seaLevel(level, missile.position());
		}
		nbt.putDouble("sea_level", sea);
	}

	public static boolean cruise(Entity missile, double horizToTarget) {
		return wants(missile) && horizToTarget > TERMINAL_HORIZ;
	}

	public static double horizTo(Entity missile, Vec3 target) {
		if (missile == null || target == null) {
			return Double.POSITIVE_INFINITY;
		}
		return Math.hypot(target.x - missile.getX(), target.z - missile.getZ());
	}

	/** 中段只沿水平飞向目标，高度跟贴海线，禁止大角度扎海。 */
	public static Vec3 cruiseDir(Vec3 pos, Vec3 vel, Vec3 cruiseAim) {
		if (pos == null) {
			return new Vec3(0.0, 0.0, 1.0);
		}
		Vec3 aim = cruiseAim == null ? pos : cruiseAim;
		Vec3 h = new Vec3(aim.x - pos.x, 0.0, aim.z - pos.z);
		Vec3 horiz;
		if (h.lengthSqr() > 1.0e-6) {
			horiz = h.normalize();
		} else if (vel != null && (vel.x * vel.x + vel.z * vel.z) > 1.0e-6) {
			horiz = new Vec3(vel.x, 0.0, vel.z).normalize();
		} else {
			horiz = new Vec3(0.0, 0.0, 1.0);
		}
		double remain = Math.max(40.0, Math.hypot(aim.x - pos.x, aim.z - pos.z));
		double yErr = aim.y - pos.y;
		double slope = yErr / remain;
		if (yErr > 0.5) {
			slope = Math.max(slope, 0.20);
		} else if (slope < -0.16) {
			slope = -0.16;
		}
		if (slope > 0.28) {
			slope = 0.28;
		}
		Vec3 dir = new Vec3(horiz.x, slope, horiz.z);
		double len = dir.length();
		return len < 1.0e-8 ? horiz : dir.scale(1.0 / len);
	}

	public static Vec3 cruiseAim(Level level, Entity missile, Vec3 pos, Vec3 target) {
		if (pos == null) {
			return target;
		}
		Vec3 tgt = target == null ? pos : target;
		double hx = tgt.x - pos.x;
		double hz = tgt.z - pos.z;
		double floor = floorY(level, missile, pos.x, pos.z, hx, hz);
		double midX = pos.x + hx * 0.45;
		double midZ = pos.z + hz * 0.45;
		double mid = floorY(level, missile, midX, midZ, hx, hz);
		if (mid > floor) {
			floor = mid;
		}
		double horiz = Math.hypot(hx, hz);
		double aimY = floor;
		if (horiz < 220.0) {
			double t = Math.max(0.0, Math.min(1.0, (220.0 - horiz) / 80.0));
			aimY = floor + (tgt.y - floor) * t;
		}
		return new Vec3(tgt.x, aimY, tgt.z);
	}

	public static double floorY(Level level, Entity missile, double x, double z, double hx, double hz) {
		double sea = 63.0;
		if (missile != null) {
			double tagged = missile.getPersistentData().getDouble("sea_level");
			if (Double.isFinite(tagged) && tagged > -64.0) {
				sea = tagged;
			}
		}
		if (level instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			sea = RadarSeaMask.seaLevel(sl, new Vec3(x, sea, z));
		}
		double floor = sea + CLEAR;
		if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return floor;
		}
		double nh = Math.hypot(hx, hz);
		double nx = nh > 1.0e-4 ? hx / nh : 0.0;
		double nz = nh > 1.0e-4 ? hz / nh : 1.0;
		int seaI = (int) Math.round(sea);
		int[] dist = {0, 16, 40, 72, 112};
		for (int d : dist) {
			int h = RadarTerrainLos.sampleLoadedHeight(sl, x + nx * d, z + nz * d, seaI);
			if (h == Integer.MIN_VALUE) {
				continue;
			}
			double pad = h + CLEAR;
			if (pad > floor) {
				floor = pad;
			}
		}
		return floor;
	}
}
