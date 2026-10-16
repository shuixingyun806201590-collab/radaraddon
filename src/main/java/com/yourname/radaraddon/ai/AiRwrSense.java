package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.ew.EwDfModel;
import com.yourname.radaraddon.ew.EwDfStep;
import com.yourname.radaraddon.ew.EwJamSpot;
import com.yourname.radaraddon.ew.EwRwrOut;
import com.yourname.radaraddon.ew.EwRwrSampler;
import com.yourname.radaraddon.guidance.RadiatingEmitterEntry;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * AI 对辐射源的唯一入口。采样、测向、火控锁定都从这里走，不把辐射源表交出去。
 */
public final class AiRwrSense {
	private static final Logger LOG = LogManager.getLogger("ai-rwr");
	private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<Long, AiRwrPicture>> PICTURES =
			new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<Long, AiRwrDwell>> DWELLS =
			new ConcurrentHashMap<>();
	private static volatile boolean trace;

	private AiRwrSense() {
	}

	public static void setTrace(boolean on) {
		trace = on;
	}

	public static boolean trace() {
		return trace;
	}

	/** ownVel 与玩家采样器一样不参与告警；留在签名里，调用方把本船速度传进来。 */
	@SuppressWarnings("unused")
	public static AiRwrPicture sense(ServerLevel sl, long ownShipId, Vec3 ownPos, Vec3 ownVel, long now) {
		if (sl == null || ownPos == null || ownShipId == 0L) return AiRwrPicture.none(now);
		String world = worldOf(sl);
		ResourceKey<Level> dim = sl.dimension();
		if (!TacticalBudget.allow(world, now)) {
			AiRwrPicture cached = picture(dim, ownShipId);
			return cached == null ? AiRwrPicture.none(now) : cached.aged(now);
		}
		AiRwrPicture cached = picture(dim, ownShipId);
		if (cached != null && now >= cached.tick() && now - cached.tick() < 10L) return cached.aged(now);
		long started = System.nanoTime();
		AiRwrPicture fresh = read(sl, ownShipId, ownPos, now);
		TacticalBudget.note(world, now, System.nanoTime() - started);
		pictures(dim).put(ownShipId, fresh);
		if (trace) {
			LOG.info("[ai-rwr] {}/sector={} localized={}", fresh.kind(), fresh.sector8(), fresh.localized());
		}
		return fresh;
	}

	public static boolean fcLockedNow(ServerLevel sl, long shipId) {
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

	public static AiArmCue armCue(ServerLevel sl, long ownShipId, Vec3 ownPos, float cueDeg) {
		if (sl == null || ownPos == null || ownShipId == 0L) return null;
		long now = sl.getGameTime();
		RadiatingEmitterEntry hit = EwRwrSampler.nearestInCue(sl, ownShipId, ownPos, cueDeg, true);
		if (enemyJam(sl, ownShipId, ownPos, now)) {
			// 被敌方束罩住：驻留按"没听到"衰减，不冻结在罩住前的进度上
			finishArm(sl, ownShipId, ownPos, now, null);
			return null;
		}
		return finishArm(sl, ownShipId, ownPos, now, hit);
	}

	/**
	 * 附近本船火控当前锁住的船。只返回选中的那一台，不把跟踪表交出去。
	 * 航母出击原来直接读 {@code RadarRegistry.getTrackingRadars}，读表留在这个入口里。
	 */
	public static AiOwnLock nearestOwnTrackingLock(ServerLevel level, Vec3 origin, double radiusSq,
			Predicate<BlockPos> eligible) {
		if (level == null || origin == null) return null;
		long bestId = 0L;
		BlockPos best = null;
		double bestDist = radiusSq;
		for (var entry : RadarRegistry.getTrackingRadars(level).entrySet()) {
			long lockId = entry.getValue() == null ? 0L : entry.getValue();
			if (lockId == 0L) continue;
			BlockPos pos = entry.getKey();
			if (eligible != null && !eligible.test(pos)) continue;
			double dist = VsShipCache.getBlockWorldPos(level, pos).distanceToSqr(origin);
			if (dist < bestDist) {
				bestDist = dist;
				bestId = lockId;
				best = pos;
			}
		}
		if (bestId == 0L || best == null) return null;
		return new AiOwnLock(best, bestId);
	}

	public static void clearDimension(ResourceKey<Level> dim) {
		if (dim == null) return;
		PICTURES.remove(dim);
		DWELLS.remove(dim);
	}

	public static void releaseShip(long shipId) {
		if (shipId <= 0L) return;
		for (var map : PICTURES.values()) map.remove(shipId);
		for (var map : DWELLS.values()) map.remove(shipId);
	}

	public static void clearAll() {
		PICTURES.clear();
		DWELLS.clear();
	}

	private static AiArmCue finishArm(ServerLevel sl, long ownShipId, Vec3 ownPos, long now, RadiatingEmitterEntry hit) {
		AiRwrDwell dwell = dwell(sl.dimension(), ownShipId);
		boolean present = hit != null;
		boolean fcr = present && hit.kind() == RadiatingEmitterKind.TRACKING;
		long hitShip = present ? hit.shipId() : 0L;
		Vec3 world = present ? RadiatingEmitterIndex.worldPos(sl, hit.pos()) : null;
		// AI 没有操作员手动指定：吊舱里的 hasDesignate 是"本拍有人指定"，不是"曾经定位过"。
		// 一律传 false，源消失时与玩家吊舱一样每拍 −2 衰减并立即失去定位。
		EwDfStep step = EwDfModel.step(ownShipId, now, dwell.dfTicks, dwell.dfNeed, dwell.dfShip, dwell.dfKind,
				false, false, present, hitShip, fcr, world);
		dwell.dfTicks = step.dfTicks();
		dwell.dfNeed = step.dfNeed();
		dwell.dfShip = step.dfShip();
		dwell.dfKind = step.dfKind();
		if (step.guess() != null) dwell.guess = step.guess();
		if (!step.locked()) {
			// 本拍没听到源就不给方位，只有正在听到时才给驻留中的粗方位
			return new AiArmCue(false, present ? bearingOf(ownPos, dwell.guess) : Double.NaN, 0L, null);
		}
		Vec3 guess = step.guess() != null ? step.guess() : dwell.guess;
		return new AiArmCue(true, bearingOf(ownPos, guess), step.emitterShipId(), guess);
	}

	private static AiRwrPicture read(ServerLevel sl, long ownShipId, Vec3 ownPos, long now) {
		EwRwrOut out = new EwRwrOut();
		EwRwrSampler.sample(sl, ownShipId, ownPos, out);
		boolean inbound = false;
		for (int sector = 0; sector < 8; sector++) {
			if (EwRwrSampler.sectorKind(out.packed, sector) == EwRwrOut.MSL) inbound = true;
		}
		AiRwrKind kind = out.rwrKind >= 2 ? AiRwrKind.FCR : out.rwrKind == 1 ? AiRwrKind.SEARCH : AiRwrKind.NONE;
		int sector = out.threatDir;
		if (out.threatLevel <= 0 && kind == AiRwrKind.NONE && !inbound) sector = -1;
		boolean localized = !enemyJam(sl, ownShipId, ownPos, now) && out.locked;
		long emitter = 0L;
		AiRwrBand band = AiRwrBand.UNKNOWN;
		if (localized) {
			emitter = out.radarShipId;
			band = bandOf(ownPos, out.radarWorld);
		}
		double bearing = out.bearingDeg;
		if (Double.isNaN(bearing) && sector >= 0) bearing = sector * 45.0;
		int level = Math.max(0, Math.min(2, out.threatLevel));
		return new AiRwrPicture(now, level, kind, sector, out.locked, inbound, localized, emitter, bearing, band, 0L);
	}

	private static boolean enemyJam(ServerLevel sl, long ownShipId, Vec3 ownPos, long now) {
		for (EwJamSpot spot : JammingRegistry.allVictimSpots(sl)) {
			if (spot == null || !spot.covers(ownPos, now)) continue;
			if (spot.jammerShipId == ownShipId) continue;
			if (spot.jammerShipId != 0L && IffRegistry.isFriend(sl, ownShipId, spot.jammerShipId)) continue;
			return true;
		}
		return false;
	}

	private static AiRwrBand bandOf(Vec3 own, Vec3 radar) {
		if (own == null || radar == null) return AiRwrBand.UNKNOWN;
		double distance = own.distanceTo(radar);
		if (distance < 2000.0) return AiRwrBand.NEAR;
		if (distance < 5000.0) return AiRwrBand.MID;
		return AiRwrBand.FAR;
	}

	private static double bearingOf(Vec3 own, Vec3 guess) {
		if (own == null || guess == null) return Double.NaN;
		return Math.toDegrees(Math.atan2(guess.z - own.z, guess.x - own.x));
	}

	private static String worldOf(ServerLevel sl) {
		try {
			return sl.dimension().location().toString();
		} catch (Throwable ignored) {
			return "level-" + System.identityHashCode(sl);
		}
	}

	private static AiRwrPicture picture(ResourceKey<Level> dim, long shipId) {
		var map = PICTURES.get(dim);
		return map == null ? null : map.get(shipId);
	}

	private static ConcurrentHashMap<Long, AiRwrPicture> pictures(ResourceKey<Level> dim) {
		return PICTURES.computeIfAbsent(dim, key -> new ConcurrentHashMap<>());
	}

	private static AiRwrDwell dwell(ResourceKey<Level> dim, long shipId) {
		return DWELLS.computeIfAbsent(dim, key -> new ConcurrentHashMap<>())
				.computeIfAbsent(shipId, key -> new AiRwrDwell());
	}
}
