package com.yourname.radaraddon.wingman;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.carrier.CarrierSteer;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Assembly radar queries use the shared measurement model; displayed contacts come from its track file.
 */
public final class WingmanSensorTick {

	/** Standard-target reference distance of this compact receiver, never a detection cap. */
	public static final double RANGE = 4000.0;
	public static final float AZ_HALF = 55f;
	public static final float EL_HALF = 18f;
	public static final int MAX_CONTACTS = 16;

	private WingmanSensorTick() {}

	public static List<AirborneRadarTarget> scan(ServerLevel sl, LoyalWingmanEntity wm) {
		if (sl == null || wm == null) return List.of();
		if (wm.lastRadarScanLevel == sl && wm.lastRadarScanGameTime == sl.getGameTime()) {
			wm.lastSearch = picture(wm);
			return wm.lastSearch;
		}
		wm.lastRadarScanLevel = sl;
		wm.lastRadarScanGameTime = sl.getGameTime();
		AirborneRadarBlockEntity radar = radarOn(wm);
		if (radar == null) {
			wm.lastSearch = List.of();
			return wm.lastSearch;
		}
		AesaArrayBlockEntity antenna = antennaOn(wm);
		if (wm.lastRadarAntenna != antenna) {
			wm.lastRadarAntenna = antenna;
			wm.radarAntennaBindingKey = java.util.concurrent.ThreadLocalRandom.current().nextLong(1L, Long.MAX_VALUE);
		}
		var fit = antenna == null ? null : antenna.radarProfile();
		ScanContext ctx = fit == null ? null : ScanContext.forWingman(sl, wm, ownShip(sl, wm),
				wm.position(), fit, antenna.getBlockPos(), radar.getRadarReceiverKey() ^ wm.radarAntennaBindingKey);
		boolean operational = ctx != null && WingmanPower.canFly(wm) && !wm.isCrashing()
				&& com.yourname.radaraddon.sensor.SensorCore.enabled();
		com.yourname.radaraddon.sensor.RadarFrame raw = null;
		if (operational) {
			try {
				var frames = com.yourname.radaraddon.radar.SensorScanOps.fillAirborneDwell(radar, sl, ctx, false);
				if (frames != null && frames.length > 0) raw = frames[0];
			} catch (RuntimeException failedQuery) {
				operational = false;
			}
		}
		long requested = wm.lockShipId != 0L ? wm.lockShipId : radar.getPrimaryRadarLockId();
		radar.ingestExternalRadarFrame(raw, ctx, fit, requested, 20, operational);
		// Only the receiver's estimated track picture is exposed. A failed/disabled query has no truth fallback.
		List<AirborneRadarTarget> out = picture(wm);
		wm.lastSearch = out;
		com.yourname.radaraddon.observer.ReplayCombatHooks.wingman(sl, wm.getUUID(), wm.position(), radar, out);
		return out;
	}

	/** A single exact carried receiver, never another wingman's station or a nearby world radar. */
	public static com.yourname.radaraddon.radar.RadarObservation observation(LoyalWingmanEntity wm, long target) {
		AirborneRadarBlockEntity radar = radarOn(wm);
		var observation = radar == null || target == 0L ? null : radar.getRadarObservation(target);
		AesaArrayBlockEntity antenna = antennaOn(wm);
		if (observation != null && (!wm.isAlive() || !WingmanPower.canFly(wm) || wm.isCrashing()
				|| !com.yourname.radaraddon.sensor.SensorCore.enabled() || antenna == null
				|| antenna != wm.lastRadarAntenna || antenna.radarProfile() != radar.getRadarProfile())) {
			// A loss edge must revoke capture, so restoring power before the next dwell cannot resurrect it.
			if (radar.isRfReady()) radar.ingestExternalRadarFrame(null, null, null,
					radar.getPrimaryRadarLockId(), 20, false);
			observation = radar.getRadarObservation(target);
			if (observation != null) observation = observation.memoryAt(wm.level().getGameTime());
		}
		return observation != null && observation.usable() ? observation : null;
	}

	public static com.yourname.radaraddon.radar.RadarObservation stableObservation(LoyalWingmanEntity wm, long target) {
		AirborneRadarBlockEntity radar = radarOn(wm);
		var observation = observation(wm, target);
		return radar != null && radar.isRfReady() && radar.getPrimaryRadarLockId() == target
				&& observation != null && observation.stable() && !observation.friend
				&& wm.level() instanceof ServerLevel sl && !friendlyShip(sl, wm, target) ? observation : null;
	}

	/** Re-evaluate age/heartbeat for every consumer, including station packets between scan ticks. */
	public static List<AirborneRadarTarget> picture(LoyalWingmanEntity wm) {
		AirborneRadarBlockEntity radar = radarOn(wm);
		if (radar == null) return List.of();
		List<AirborneRadarTarget> out = new ArrayList<>();
		for (AirborneRadarTarget target : radar.getSearchResults()) {
			var o = observation(wm, target.shipId());
			if (o == null) continue;
			Vec3 pos = new Vec3(o.x, o.y, o.z);
			int state = com.yourname.radaraddon.radar.AirborneTrackQuality.state(o.sampleQuality,
					o.reliableTick != Long.MIN_VALUE, o.jammed || !o.fresh(), o.ageTicks, o.observationAgeTicks, o.revisitTicks);
			out.add(new AirborneRadarTarget(o.targetId, pos, new Vec3(o.vx, o.vy, o.vz),
					pos.distanceTo(wm.position()), o.jammed, o.friend, o.ageTicks, o.quality, state,
					o.captureState, o.captureProgress, o.positionErrorMeters, o.velocityErrorMps,
					o.echoMargin, o.measurementTick, target.targetDomain, target.sizeClass));
		}
		out.sort(Comparator.comparingDouble(AirborneRadarTarget::distance));
		return out.size() <= MAX_CONTACTS ? out : new ArrayList<>(out.subList(0, MAX_CONTACTS));
	}

	/** Friendly formation/navigation retains its own cooperative position source. */
	public static boolean friendlyShip(ServerLevel sl, LoyalWingmanEntity wm, long target) {
		if (sl == null || wm == null || target == 0L) return false;
		long own = ownShip(sl, wm);
		return target == own || IffRegistry.isFriend(sl, own, target)
				|| wm.stationIff != 0 && wm.stationIff == IffRegistry.get(sl, target);
	}

	public static Vec3 navigationPosition(ServerLevel sl, LoyalWingmanEntity wm, long target) {
		if (friendlyShip(sl, wm, target)) return WingmanOps.shipWorld(sl, target);
		var observation = observation(wm, target);
		return observation == null ? null : new Vec3(observation.x, observation.y, observation.z);
	}

	private static AesaArrayBlockEntity antennaOn(LoyalWingmanEntity wm) {
		if (wm == null || wm.getContraption() == null || wm.getContraption().presentBlockEntities == null) return null;
		for (var be : wm.getContraption().presentBlockEntities.values()) {
			if (be instanceof AesaArrayBlockEntity antenna) return antenna;
		}
		return null;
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
		if (wm == null || wm.getContraption() == null || wm.getContraption().presentBlockEntities == null) return null;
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

	/** All carried airborne array models supply their actual hardware profile. */
	public static boolean hasAesa(LoyalWingmanEntity wm) {
		return antennaOn(wm) != null;
	}

	private static long ownShip(ServerLevel sl, LoyalWingmanEntity wm) {
		BlockPos st = wm.stationBlock();
		if (st == null || st.equals(BlockPos.ZERO)) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, st);
		return ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
	}
}
