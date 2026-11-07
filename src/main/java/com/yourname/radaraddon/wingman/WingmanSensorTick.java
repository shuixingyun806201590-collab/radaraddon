package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.carrier.CarrierSteer;
import com.yourname.radaraddon.carrier.GhostAircraftRegistry;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 组装件上的机载雷达不走世界 tick。从僚机实体位置扫船：机头扇区，按距最多 16。
 */
public final class WingmanSensorTick {

	public static final double RANGE = 4000.0;
	public static final float AZ_HALF = 55f;
	public static final float EL_HALF = 18f;
	public static final int MAX_CONTACTS = 16;

	private WingmanSensorTick() {}

	public static List<AirborneRadarTarget> scan(ServerLevel sl, LoyalWingmanEntity wm) {
		List<AirborneRadarTarget> raw = new ArrayList<>();
		if (sl == null || wm == null) return raw;
		if (!hasAesa(wm)) {
			wm.lastSearch = List.of();
			return wm.lastSearch;
		}
		VsShipCache.update(sl);
		Vec3 origin = wm.position();
		long own = ownShip(sl, wm);
		AirborneRadarBlockEntity radar = radarOn(wm);
		if (radar != null && com.yourname.radaraddon.sensor.SensorCore.enabled()) {
			try {
				ScanContext ctx = ScanContext.forWingman(sl, wm, own, origin);
				var frame = com.yourname.radaraddon.radar.SensorScanOps.fillAirborne(radar, sl, ctx);
				if (frame != null) {
					raw.addAll(com.yourname.radaraddon.radar.SensorScanOps.toAirborne(
							frame, origin, sl, RANGE, own));
					raw.sort(Comparator.comparingDouble(AirborneRadarTarget::distance));
					List<AirborneRadarTarget> out = raw.size() <= MAX_CONTACTS
							? raw : new ArrayList<>(raw.subList(0, MAX_CONTACTS));
					wm.lastSearch = out;
					radar.ingestExternalSearch(out);
					if (wm.lockShipId != 0L) {
						radar.forceLockId(wm.lockShipId);
					}
					java.util.List<Long> ids = radar.getLockedShipIds();
					com.yourname.radaraddon.observer.ReplayCombatHooks.wingman(sl,wm.getUUID(),origin,radar,out);
					if (ids.isEmpty() && wm.lockShipId != 0L) {
						ids = java.util.List.of(wm.lockShipId);
					}
					BlockPos key = wm.stationBlock();
					if (key == null || key.equals(BlockPos.ZERO)) {
						key = wm.blockPosition();
					}
					if (!ids.isEmpty()) {
						com.yourname.radaraddon.RadarRegistry.syncLocks(sl, key, ids, ids.get(0));
					}
					return out;
				}
			} catch (Throwable ignored) {
			}
		}
		long now = sl.getGameTime();
		boolean airJam = com.yourname.radaraddon.ew.GroundEwIndex.isAirJammed(sl, origin, own);
		for (VsShipCache.CachedShip ship : VsShipCache.queryAround(sl, origin, RANGE, Double.NEGATIVE_INFINITY)) {
			long id = ship.id();
			if (id == own || id <= 0L) continue;
			Vec3 shipPos = ship.predictedPos(now);
			double dist = shipPos.distanceTo(origin);
			if (dist > RANGE) continue;
			if (!inNoseSector(wm, origin, shipPos)) continue;
			boolean jammed = airJam || JammingRegistry.isJamming(sl, id, origin, RANGE);
			raw.add(new AirborneRadarTarget(id, shipPos, ship.vel() != null ? ship.vel() : Vec3.ZERO,
					dist, jammed, IffRegistry.isFriend(sl, own, id)));
		}
		for (var g : GhostAircraftRegistry.inRange(sl, origin, RANGE)) {
			if (own != 0L && g.hostShipId() == own) continue;
			if (!inNoseSector(wm, origin, g.pos())) continue;
			double dist = g.pos().distanceTo(origin);
			boolean jammed = airJam || JammingRegistry.isJamming(sl, g.id(), origin, RANGE);
			raw.add(new AirborneRadarTarget(g.id(), g.pos(), g.vel(), dist, jammed,
					IffRegistry.isFriend(sl, own, g.hostShipId())));
		}
		long selfId = WingmanContactRegistry.idOf(wm.getUUID());
		for (var c : WingmanContactRegistry.inRange(sl, origin, RANGE)) {
			if (c.id == selfId) continue;
			if (own != 0L && c.hostShipId == own) continue;
			if (!inNoseSector(wm, origin, c.pos)) continue;
			double dist = c.pos.distanceTo(origin);
			boolean jammed = airJam || JammingRegistry.isJamming(sl, c.id, origin, RANGE);
			raw.add(new AirborneRadarTarget(c.id, c.pos, c.vel, dist, jammed,
					IffRegistry.isFriend(sl, own, c.hostShipId)));
		}
		raw.sort(Comparator.comparingDouble(AirborneRadarTarget::distance));
		List<AirborneRadarTarget> out = raw.size() <= MAX_CONTACTS ? raw : new ArrayList<>(raw.subList(0, MAX_CONTACTS));
		wm.lastSearch = out;
		if (radar == null) radar = radarOn(wm);
		if (radar != null) {
			radar.ingestExternalSearch(out);
			if (wm.lockShipId != 0L) {
				radar.forceLockId(wm.lockShipId);
			}
			java.util.List<Long> ids = radar.getLockedShipIds();
			com.yourname.radaraddon.observer.ReplayCombatHooks.wingman(sl,wm.getUUID(),origin,radar,out);
			if (ids.isEmpty() && wm.lockShipId != 0L) {
				ids = java.util.List.of(wm.lockShipId);
			}
			BlockPos key = wm.stationBlock();
			if (key == null || key.equals(BlockPos.ZERO)) {
				key = wm.blockPosition();
			}
			if (!ids.isEmpty()) {
				com.yourname.radaraddon.RadarRegistry.syncLocks(sl, key, ids, ids.get(0));
			}
		}
		return out;
	}

	public static boolean inNoseSector(LoyalWingmanEntity wm, Vec3 origin, Vec3 tgt) {
		if (wm == null || origin == null || tgt == null) return false;
		double dx = tgt.x - origin.x;
		double dy = tgt.y - origin.y;
		double dz = tgt.z - origin.z;
		double horiz = Math.hypot(dx, dz);
		if (horiz < 1.0e-4 && Math.abs(dy) < 1.0e-4) return true;
		float brg = CarrierSteer.yawFromDir(dx, dz);
		float yawErr = Math.abs(CarrierSteer.shortestDeltaYaw(wm.yaw, brg));
		if (yawErr > AZ_HALF) return false;
		float el = (float) Math.toDegrees(Math.atan2(dy, Math.max(horiz, 1.0e-3)));
		return Math.abs(el - wm.pitch) <= EL_HALF;
	}

	public static AirborneRadarBlockEntity radarOn(LoyalWingmanEntity wm) {
		if (wm == null || wm.getContraption() == null) return null;
		for (var be : wm.getContraption().presentBlockEntities.values()) {
			if (be instanceof AirborneRadarBlockEntity r) {
				if (r.getLevel() != wm.level()) {
					r.setLevel(wm.level());
				}
				return r;
			}
		}
		return null;
	}

	/** 站台 GPS 探 VS 必须机体上有 {@code radaraddon:aesa_array}。只读组装件，不 {@code getBlockEntity}。 */
	public static boolean hasAesa(LoyalWingmanEntity wm) {
		if (wm == null || wm.getContraption() == null) return false;
		var c = wm.getContraption();
		if (c.presentBlockEntities != null) {
			for (var be : c.presentBlockEntities.values()) {
				if (be instanceof AesaArrayBlockEntity) return true;
			}
		}
		if (c.getBlocks() == null || c.getBlocks().isEmpty()) return false;
		var aesa = RadarAddonMod.AESA_ARRAY_BLOCK.get();
		for (var info : c.getBlocks().values()) {
			if (info != null && info.state() != null && info.state().is(aesa)) return true;
		}
		return false;
	}

	private static long ownShip(ServerLevel sl, LoyalWingmanEntity wm) {
		BlockPos st = wm.stationBlock();
		if (st == null || st.equals(BlockPos.ZERO)) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, st);
		return ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
	}
}
