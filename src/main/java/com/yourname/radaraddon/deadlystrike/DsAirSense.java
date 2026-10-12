package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.combat.RwrScan;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 空战积木只读感知：火控锁定、来袭导弹方位。顶层类，禁止内部类型。
 */
public final class DsAirSense {

	private DsAirSense() {
	}

	public static boolean fcLocked(ServerLevel sl, long shipId, Vec3 own) {
		if (sl == null || shipId <= 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return false;
		}
		IlluminatePulse pulse = SensorIlluminateIndex.highest(sl, shipId);
		if (pulse != null && pulse.sourceId != shipId && pulse.rank() >= 2) {
			if (pulse.sourceId == 0L || !IffRegistry.isFriend(sl, shipId, pulse.sourceId)) {
				return true;
			}
		}
		if (RadarRegistry.isShipIlluminated(sl, shipId)) {
			for (BlockPos pos : RadarRegistry.getIlluminators(sl, shipId)) {
				if (IncomingMunitionFilter.isHostileRadarSource(sl, shipId, pos)) {
					return true;
				}
			}
		}
		return false;
	}

	public static boolean missileInbound(ServerLevel sl, long shipId, Vec3 own) {
		return nearestMissile(sl, shipId, own) != null;
	}

	public static Entity nearestMissile(ServerLevel sl, long shipId, Vec3 own) {
		if (sl == null || own == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return null;
		}
		RwrScan.Contact hit = RwrScan.nearestInbound(sl, shipId, own, CombatRangeConfig.ESM_MISSILE);
		if (hit != null && hit.entity() != null) {
			return hit.entity();
		}
		return scanNearbyMunition(sl, shipId, own, 640.0);
	}

	private static Entity scanNearbyMunition(ServerLevel sl, long shipId, Vec3 own, double range) {
		AABB box = new AABB(own.x - range, own.y - range, own.z - range,
				own.x + range, own.y + range, own.z + range);
		List<Entity> list = VS2ReflectionHelper.getEntitiesSafe(sl, box, null);
		if (list == null || list.isEmpty()) {
			return null;
		}
		Vec3 vel = RwrScan.ownVel(sl, shipId);
		double hull = RwrScan.hullHalf(sl, shipId);
		Entity nearest = null;
		double best = Double.MAX_VALUE;
		for (Entity e : list) {
			if (e == null || !e.isAlive() || !RwrScan.isMunition(e)) {
				continue;
			}
			if (IncomingMunitionFilter.ignoreForWarnAndAps(sl, shipId, own, e)) {
				continue;
			}
			if (!RwrScan.inboundToSelf(sl, shipId, own, vel, hull, e)) {
				continue;
			}
			double d = e.position().distanceToSqr(own);
			if (d >= best) {
				continue;
			}
			best = d;
			nearest = e;
		}
		return nearest;
	}

	public static double crankHeadingDeg(Vec3 own, double curYaw, double tx, double tz, double offsetDeg,
			int preferSide) {
		double off = offsetDeg;
		if (!(off >= 25.0) || !(off <= 70.0)) {
			off = 45.0;
		}
		if (own == null || !Double.isFinite(tx) || !Double.isFinite(tz)) {
			return curYaw;
		}
		double dx = tx - own.x;
		double dz = tz - own.z;
		if (dx * dx + dz * dz < 1.0e-4) {
			return curYaw;
		}
		double los = Math.toDegrees(Math.atan2(dx, dz));
		double right = wrapDeg(los + off);
		double left = wrapDeg(los - off);
		if (preferSide > 0) {
			return right;
		}
		if (preferSide < 0) {
			return left;
		}
		double dr = Math.abs(wrapDeg(right - curYaw));
		double dl = Math.abs(wrapDeg(left - curYaw));
		return dr <= dl ? right : left;
	}

	public static int crankSide(Vec3 own, double curYaw, double tx, double tz, double offsetDeg, int prevSide) {
		double off = offsetDeg;
		if (!(off >= 25.0) || !(off <= 70.0)) {
			off = 45.0;
		}
		if (own == null || !Double.isFinite(tx) || !Double.isFinite(tz)) {
			return prevSide == 0 ? 1 : prevSide;
		}
		double dx = tx - own.x;
		double dz = tz - own.z;
		if (dx * dx + dz * dz < 1.0e-4) {
			return prevSide == 0 ? 1 : prevSide;
		}
		double los = Math.toDegrees(Math.atan2(dx, dz));
		double right = wrapDeg(los + off);
		double left = wrapDeg(los - off);
		double dr = Math.abs(wrapDeg(right - curYaw));
		double dl = Math.abs(wrapDeg(left - curYaw));
		if (prevSide != 0 && Math.abs(dr - dl) < 18.0) {
			return prevSide > 0 ? 1 : -1;
		}
		return dr <= dl ? 1 : -1;
	}

	public static double notchHeadingDeg(ServerLevel sl, long shipId, Vec3 own, double curYaw, double offsetDeg) {
		double off = offsetDeg > 1.0 ? offsetDeg : 90.0;
		Entity missile = nearestMissile(sl, shipId, own);
		double los = curYaw;
		if (missile != null && own != null) {
			double dx = missile.getX() - own.x;
			double dz = missile.getZ() - own.z;
			if (dx * dx + dz * dz > 1.0e-6) {
				los = Math.toDegrees(Math.atan2(dx, dz));
			}
		}
		double a = wrapDeg(los + off);
		double b = wrapDeg(los - off);
		double da = Math.abs(wrapDeg(a - curYaw));
		double db = Math.abs(wrapDeg(b - curYaw));
		return da <= db ? a : b;
	}

	public static double wrapDeg(double a) {
		double x = a;
		while (x > 180.0) {
			x -= 360.0;
		}
		while (x < -180.0) {
			x += 360.0;
		}
		return x;
	}
}
