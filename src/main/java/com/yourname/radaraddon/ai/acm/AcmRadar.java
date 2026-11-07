package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.ai.AiLockWarnServer;
import com.yourname.radaraddon.ai.BvrRadarGate;
import com.yourname.radaraddon.ai.BvrRadarShot;
import com.yourname.radaraddon.ew.GroundEwIndex;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.sensor.RadarAltitudeGain;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Own radar for one ACM aircraft.
 * <ul>
 *   <li>Real airborne radar on the ship (AirborneCrewBus.radarOf + existing BE only): its search results and
 *   locks; a lock is only requested on a ship the radar itself currently reports.</li>
 *   <li>Otherwise a virtual nose radar: every second, hostile aircraft within {@link AcmRadarModel#MAX_RANGE}
 *   inside the +-60 deg gimbal, closer than their {@link AcmRadarModel#detectRange} (baked echo ring when the
 *   target has one, else hull-AABB RCS proxy, ~3000 blocks fighter-vs-fighter; burn-through only while our own
 *   radar sits in a jamming cover) and with clear line of sight. Its lock is published like every AI lock
 *   (AiLockWarnServer: tracking registration + illumination), so the target's RWR sees it and semi-active
 *   missiles get their illumination.</li>
 * </ul>
 * Reports carry range-proportional noise. No ship list is ever handed to the brain directly.
 */
public final class AcmRadar {
	public static final double GIMBAL_DEG = AcmRadarModel.GIMBAL_DEG;
	public static final int SCAN_EVERY = 20;
	public static final int TRACK_EVERY = 5;
	public static final int MAX_SCAN = 12;

	private final Random rng;
	private final List<Long> detected = new ArrayList<>();
	private final List<Double> detectRange = new ArrayList<>();
	private long virtualLock;
	private double virtualLockRange;
	private boolean warnOn;
	private long realLockSet;
	private boolean realRadar;

	public AcmRadar(long seed) {
		this.rng = new Random(seed);
	}

	public boolean realRadar() {
		return realRadar;
	}

	/** @return ship id my radar holds locked after this tick (0 = none). */
	public long tick(ServerLevel sl, BlockPos worldPosition, long myId, Vec3 own, Vec3 nose, double ownMps,
			AcmPerception perception, long now, int tickCounter, long wantLock) {
		AirborneRadarBlockEntity radar = realRadar(sl, myId);
		realRadar = radar != null;
		if (radar != null) {
			dropVirtual(sl, worldPosition, myId);
			return tickReal(sl, radar, myId, own, perception, now, tickCounter, wantLock);
		}
		releaseReal(sl, myId);
		return tickVirtual(sl, worldPosition, myId, own, nose, ownMps, perception, now, tickCounter, wantLock);
	}

	private static AirborneRadarBlockEntity realRadar(ServerLevel sl, long myId) {
		BlockPos rp = AirborneCrewBus.radarOf(myId);
		if (rp == null) return null;
		BlockEntity be = ExistingBlockEntities.get(sl, rp);
		if (be instanceof AirborneRadarBlockEntity r && !r.isRemoved() && r.isPowered()) return r;
		return null;
	}

	private long tickReal(ServerLevel sl, AirborneRadarBlockEntity radar, long myId, Vec3 own,
			AcmPerception perception, long now, int tickCounter, long wantLock) {
		List<AirborneRadarTarget> results = radar.getSearchResults();
		boolean reported = false;
		if (tickCounter % SCAN_EVERY == 0) {
			for (AirborneRadarTarget t : results) {
				if (t == null || t.iffFriend() || t.shipId() == myId || t.pos() == null) continue;
				if (!AcmSense.hostile(sl, myId, t.shipId())) continue;
				Vec3 v = t.vel() == null ? Vec3.ZERO : t.vel();
				report(perception, t.shipId(), own, t.pos(), v.scale(1.0 / 20.0), now, 1.0);
			}
		}
		for (AirborneRadarTarget t : results) {
			if (t != null && t.shipId() == wantLock) reported = true;
		}
		List<Long> locks = radar.getLockedShipIds();
		if (realLockSet != 0L && realLockSet != wantLock && locks.contains(realLockSet)) {
			radar.unlock(realLockSet, sl);
			locks.remove(Long.valueOf(realLockSet));
			realLockSet = 0L;
		}
		if (wantLock != 0L && !locks.contains(wantLock) && reported) {
			radar.lock(wantLock, sl);
			realLockSet = wantLock;
			locks = radar.getLockedShipIds();
		}
		long held = wantLock != 0L && locks.contains(wantLock) ? wantLock : (locks.isEmpty() ? 0L : locks.get(0));
		if (held != 0L && tickCounter % TRACK_EVERY == 0) {
			Optional<VsShipCache.CachedShip> c = VsShipCache.get(sl, held);
			if (c.isPresent()) {
				VsShipCache.CachedShip s = c.get();
				Vec3 v = s.vel() == null ? Vec3.ZERO : s.vel();
				report(perception, held, own, s.predictedPos(now), v.scale(1.0 / 20.0), now, 0.3);
			}
		}
		return held;
	}

	private void releaseReal(ServerLevel sl, long myId) {
		if (realLockSet == 0L) return;
		AirborneRadarBlockEntity radar = realRadar(sl, myId);
		if (radar != null) radar.unlock(realLockSet, sl);
		realLockSet = 0L;
	}

	private long tickVirtual(ServerLevel sl, BlockPos worldPosition, long myId, Vec3 own, Vec3 nose, double ownMps,
			AcmPerception perception, long now, int tickCounter, long wantLock) {
		if (tickCounter % SCAN_EVERY == 0) {
			detected.clear();
			detectRange.clear();
			int checked = 0;
			boolean jammed = ownRadarJammed(sl, own, myId);
			// ALT-1: altitude bonus, same HUD altitude as the player's radar (RadarAltitude), pair max rule.
			double obsAlt = com.yourname.radaraddon.radar.RadarAltitude.shipAltM(sl, worldPosition, own);
			int sea = com.yourname.radaraddon.RadarSeaMask.seaLevel(sl, own);
			for (VsShipCache.CachedShip s : VsShipCache.queryAround(sl, own,
					AcmRadarModel.queryRange(RadarAltitudeGain.MAX_MUL), Double.NEGATIVE_INFINITY)) {
				if (checked >= MAX_SCAN) break;
				long id = s.id();
				if (id == myId || id <= 0L) continue;
				Vec3 p = s.predictedPos(now);
				if (p == null || !inGimbal(own, nose, p)) continue;
				double altMul = RadarAltitudeGain.pairMul(obsAlt, RadarAltitudeGain.altitudeM(p.y, sea));
				// Same scan budget as before: a contact past MAX_RANGE x its pair bonus cannot be detected.
				if (own.distanceTo(p) > Math.min(AcmRadarModel.ALT_MAX_RANGE, AcmRadarModel.MAX_RANGE * altMul)) continue;
				if (!AcmSense.hostile(sl, myId, id)) continue;
				checked++;
				double range = own.distanceTo(p);
				BvrRadarShot ring = BvrRadarGate.of(sl, own, id);
				double rMax = AcmRadarModel.detectRange(s.dx(), s.dy(), s.dz(), ring.hasRing ? ring.rMax : Double.NaN,
						jammed, altMul);
				if (range > rMax) continue;
				if (!AcmSense.airborne(sl, myId, id, p, ownMps)) continue;
				if (!AcmSense.clearLos(sl, own, p, myId, id)) continue;
				detected.add(id);
				detectRange.add(rMax);
				Vec3 v = s.vel() == null ? Vec3.ZERO : s.vel();
				report(perception, id, own, p, v.scale(1.0 / 20.0), now, 1.0);
			}
		}
		// Lock: acquire only on a ship the last scan detected; keep it while inside gimbal and range.
		if (wantLock != virtualLock) {
			dropVirtual(sl, worldPosition, myId);
			int idx = detected.indexOf(wantLock);
			if (wantLock != 0L && idx >= 0) {
				virtualLock = wantLock;
				virtualLockRange = detectRange.get(idx) * 1.1;
			}
		}
		if (virtualLock != 0L && tickCounter % TRACK_EVERY == 0) {
			Optional<VsShipCache.CachedShip> c = VsShipCache.get(sl, virtualLock);
			boolean keep = false;
			if (c.isPresent()) {
				VsShipCache.CachedShip s = c.get();
				Vec3 p = s.predictedPos(now);
				keep = p != null && inGimbal(own, nose, p) && own.distanceTo(p) <= virtualLockRange
						&& (tickCounter % (TRACK_EVERY * 4) != 0 || AcmSense.clearLos(sl, own, p, myId, virtualLock));
				if (keep) {
					com.yourname.radaraddon.observer.ReplayCombatHooks.virtualTrack(sl,myId,virtualLock,own,p);
					Vec3 v = s.vel() == null ? Vec3.ZERO : s.vel();
					report(perception, virtualLock, own, p, v.scale(1.0 / 20.0), now, 0.3);
				}
			}
			if (!keep) dropVirtual(sl, worldPosition, myId);
		}
		if (virtualLock != 0L && (tickCounter & 3) == 0) {
			AiLockWarnServer.pulse(sl, worldPosition, myId, virtualLock, null, 1, 1, true);
			warnOn = true;
		}
		return virtualLock;
	}

	private void dropVirtual(ServerLevel sl, BlockPos worldPosition, long myId) {
		if(virtualLock!=0L)com.yourname.radaraddon.observer.ReplayCombatEvents.unlock(sl,"acm"+myId);
		if (warnOn) {
			AiLockWarnServer.pulse(sl, worldPosition, myId, virtualLock, null, 0, 1, false);
			warnOn = false;
		}
		virtualLock = 0L;
	}

	private void report(AcmPerception perception, long id, Vec3 own, Vec3 p, Vec3 vBpt, long now, double scale) {
		double range = own.distanceTo(p);
		double sigma = AcmPerception.radarSigma(range) * scale;
		double nx = rng.nextGaussian() * sigma;
		double ny = rng.nextGaussian() * sigma * 0.5;
		double nz = rng.nextGaussian() * sigma;
		perception.observe(new AcmObservation(id, p.x + nx, p.y + ny, p.z + nz, vBpt.x, vBpt.y, vBpt.z,
				Double.NaN, Double.NaN, Double.NaN, sigma, AcmObservation.RADAR, now));
	}

	static boolean inGimbal(Vec3 own, Vec3 nose, Vec3 p) {
		if (own == null || nose == null || p == null) return false;
		return AcmRadarModel.inGimbal(p.x - own.x, p.y - own.y, p.z - own.z, nose.x, nose.y, nose.z);
	}

	/** Own radar inside an active jamming cover (what our own receiver would notice), never the jammer list. */
	private static boolean ownRadarJammed(ServerLevel sl, Vec3 own, long myId) {
		try {
			return JammingRegistry.isVictimJammed(sl, own) || GroundEwIndex.isAirJammed(sl, own, myId);
		} catch (Throwable t) {
			return false;
		}
	}

	public void release(ServerLevel sl, BlockPos worldPosition, long myId) {
		dropVirtual(sl, worldPosition, myId);
		releaseReal(sl, myId);
		detected.clear();
		detectRange.clear();
	}
}
