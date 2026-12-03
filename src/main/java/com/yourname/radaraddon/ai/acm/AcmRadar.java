package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.ai.AiLockWarnServer;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneTrackFile;
import com.yourname.radaraddon.radar.RadarObservation;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Own radar: physical receiver observations, or a bounded virtual receiver using the same RF kernel. */
public final class AcmRadar {
    public static final double GIMBAL_DEG = AcmRadarModel.GIMBAL_DEG;
    public static final int SCAN_EVERY = 20;
    public static final int TRACK_EVERY = 5;
    public static final int MAX_SCAN = 12;
    private static final AirborneRadarProfile VIRTUAL_FIT = AirborneRadarProfile.MECHANICAL_PD;

    private final long receiverSalt;
    private final AirborneTrackFile virtualTracks = new AirborneTrackFile();
    private long virtualLock;
    private boolean warnOn;
    private long realLockSet;
    private boolean realRadar;
    private long receiverId;
    private long heldTarget;

    public AcmRadar(long seed) {
        receiverSalt = seed;
        virtualTracks.setRevisitTicks(SCAN_EVERY);
        virtualTracks.setCapturePolicy(VIRTUAL_FIT.captureSamples, VIRTUAL_FIT.captureMinTicks);
    }

    public boolean realRadar() { return realRadar; }

    /** A nonzero return is a stable fire-control track, not merely a selected or remembered target. */
    public long tick(ServerLevel sl, BlockPos worldPosition, long myId, Vec3 own, Vec3 nose, double ownMps,
                     AcmPerception perception, long now, int tickCounter, long wantLock) {
        Vec3 velocity = nose != null && nose.lengthSqr() > 1.0e-8 ? nose.normalize().scale(ownMps) : Vec3.ZERO;
        return tick(sl, worldPosition, myId, own, nose, velocity, ownMps, perception, now, tickCounter, wantLock);
    }

    public long tick(ServerLevel sl, BlockPos worldPosition, long myId, Vec3 own, Vec3 nose, Vec3 ownVelocity,
                     double ownMps, AcmPerception perception, long now, int tickCounter, long wantLock) {
        receiverId = myId;
        AirborneRadarBlockEntity radar = realRadar(sl, myId);
        if (radar == null && AirborneCrewBus.radarOf(myId) != null) {
            // A registered physical receiver that is unloaded cannot become an always-loaded virtual one.
            dropVirtual(sl, worldPosition, myId);
            realRadar = true;
            heldTarget = 0L;
            AcmRadarPicture.publish(sl, myId, 0L, List.of());
            return 0L;
        }
        realRadar = radar != null;
        if (radar != null) {
            dropVirtual(sl, worldPosition, myId);
            heldTarget = tickReal(sl, radar, myId, perception, now, tickCounter, wantLock);
        } else {
            releaseReal(sl, myId);
            heldTarget = tickVirtual(sl, worldPosition, myId, own, nose, ownVelocity, perception, now, tickCounter, wantLock);
        }
        return canFire(sl, heldTarget) ? heldTarget : 0L;
    }

    private static AirborneRadarBlockEntity realRadar(ServerLevel sl, long myId) {
        BlockPos rp = AirborneCrewBus.radarOf(myId);
        BlockEntity be = rp == null ? null : ExistingBlockEntities.get(sl, rp);
        // A failed/disabled fitted receiver does not grant an invisible backup radar.
        return be instanceof AirborneRadarBlockEntity r && !r.isRemoved() ? r : null;
    }

    private long tickReal(ServerLevel sl, AirborneRadarBlockEntity radar, long myId,
                          AcmPerception perception, long now, int tickCounter, long wantLock) {
        List<RadarObservation> picture = new ArrayList<>();
        for (AirborneRadarTarget target : radar.getSearchResults()) {
            if (target == null || target.iffFriend() || target.shipId() == myId) continue;
            if (!AcmSense.hostile(sl, myId, target.shipId())) continue;
            RadarObservation observation = radar.getRadarObservation(target.shipId());
            if (observation == null || !observation.usable()) continue;
            if (!radar.isRfReady()) observation = observation.memoryAt(now);
            picture.add(observation);
            perception.observe(AcmObservation.radar(observation));
        }
        List<Long> locks = radar.getRadarLockedShipIds();
        if (realLockSet != 0L && realLockSet != wantLock && locks.contains(realLockSet)) {
            radar.unlock(realLockSet, sl);
            realLockSet = 0L;
            locks = radar.getRadarLockedShipIds();
        }
        RadarObservation requested = wantLock == 0L ? null : radar.getRadarObservation(wantLock);
        if (wantLock != 0L && !locks.contains(wantLock) && requested != null && requested.usable()
                && radar.isRfReady() && AcmSense.hostile(sl, myId, wantLock)) {
            radar.lock(wantLock, sl);
            realLockSet = wantLock;
            locks = radar.getRadarLockedShipIds();
        }
        long held = wantLock != 0L && locks.contains(wantLock) ? wantLock : (locks.isEmpty() ? 0L : locks.get(0));
        RadarObservation locked = held == 0L ? null : radar.getRadarObservation(held);
        if (locked != null && !radar.isRfReady()) locked = locked.memoryAt(now);
        if (locked != null && locked.usable()) {
            boolean present = false;
            for (RadarObservation observation : picture) if (observation.targetId == locked.targetId) present = true;
            if (!present) picture.add(locked);
            perception.observe(AcmObservation.radar(locked));
        }
        AcmRadarPicture.publish(sl, myId, radar.isRfReady() ? held : 0L, picture);
        return held;
    }

    private void releaseReal(ServerLevel sl, long myId) {
        if (realLockSet == 0L) return;
        AirborneRadarBlockEntity radar = realRadar(sl, myId);
        if (radar != null) radar.unlock(realLockSet, sl);
        realLockSet = 0L;
    }

    private long tickVirtual(ServerLevel sl, BlockPos worldPosition, long myId, Vec3 own, Vec3 nose, Vec3 ownVelocity,
                             AcmPerception perception, long now, int tickCounter, long wantLock) {
        long key = myId ^ Long.rotateLeft(worldPosition.asLong(), 17) ^ receiverSalt ^ 0x41434d5241444152L;
        virtualTracks.setSourceKey(key == 0L ? 1L : key);
        if (wantLock != virtualLock) {
            virtualTracks.releaseCapture(virtualLock);
            dropVirtual(sl, worldPosition, myId);
            if (wantLock != 0L && virtualTracks.requestCapture(wantLock, now)) {
                virtualLock = wantLock;
                com.yourname.radaraddon.ew.AiGroundEwIndex.activateNoiseForLock(sl, myId, wantLock);
            }
        }
        boolean search = tickCounter % SCAN_EVERY == 0;
        if (search || virtualLock != 0L && tickCounter % TRACK_EVERY == 0) {
            RadarFrame frame = SensorScanOps.virtualAirborneFrame(sl, myId, own, ownVelocity, nose, VIRTUAL_FIT,
                    search ? 0L : virtualLock, MAX_SCAN);
            int accepted = 0;
            for (RadarSpan span : frame.spans) {
                if (accepted >= MAX_SCAN) break;
                if (span == null || span.friend || span.shipId == myId || span.shipId == 0L) continue;
                if (!AcmSense.hostile(sl, myId, span.shipId)) continue;
                if (!span.pdPass && span.pd < 0.28f) continue;
                if (span.measurementTick == Long.MIN_VALUE || span.measurementTick > now) continue;
                virtualTracks.observe(span.shipId, span.cx, span.cy, span.cz, span.vx, span.vy, span.vz,
                        span.measurementTick, false, false, span.pd, span.margin, span.positionErrorMeters, span.velocityErrorMps);
                accepted++;
            }
            if (virtualLock == 0L && wantLock != 0L && virtualTracks.requestCapture(wantLock, now)) {
                virtualLock = wantLock;
                com.yourname.radaraddon.ew.AiGroundEwIndex.activateNoiseForLock(sl, myId, wantLock);
            }
        }
        virtualTracks.prune(now);
        List<RadarObservation> picture = new ArrayList<>();
        for (var slot : virtualTracks.slots()) {
            RadarObservation observation = virtualTracks.observation(slot.id, now);
            if (observation == null || !observation.usable()) continue;
            picture.add(observation);
            perception.observe(AcmObservation.radar(observation));
        }
        RadarObservation selected = virtualLock == 0L ? null : virtualTracks.observation(virtualLock, now);
        if (virtualLock != 0L && (selected == null || !selected.usable())) dropVirtual(sl, worldPosition, myId);
        boolean stable = selected != null && selected.stable();
        if (stable && (tickCounter & 3) == 0) {
            AiLockWarnServer.pulse(sl, worldPosition, myId, virtualLock, null, 1, 1, true);
            warnOn = true;
        } else if (!stable && warnOn) {
            AiLockWarnServer.pulse(sl, worldPosition, myId, virtualLock, null, 0, 1, false);
            warnOn = false;
        }
        AcmRadarPicture.publish(sl, myId, virtualLock, picture);
        return virtualLock;
    }

    /** Rechecked at the queued native launch commit, after the world has advanced its sensors. */
    public boolean canFire(ServerLevel level, long target) {
        if (target == 0L || target != heldTarget) return false;
        if (realRadar) {
            AirborneRadarBlockEntity radar = realRadar(level, receiverId);
            RadarObservation observation = radar == null ? null : radar.getRadarObservation(target);
            return radar != null && radar.isRfReady() && radar.getRadarLockedShipIds().contains(target)
                    && observation != null && observation.stable();
        }
        return AcmRadarPicture.stableLock(level, receiverId, target);
    }

    private void dropVirtual(ServerLevel sl, BlockPos worldPosition, long myId) {
        if (virtualLock != 0L) com.yourname.radaraddon.observer.ReplayCombatEvents.unlock(sl, "acm" + myId);
        if (warnOn) {
            AiLockWarnServer.pulse(sl, worldPosition, myId, virtualLock, null, 0, 1, false);
            warnOn = false;
        }
        virtualLock = 0L;
    }

    static boolean inGimbal(Vec3 own, Vec3 nose, Vec3 p) {
        if (own == null || nose == null || p == null) return false;
        return AcmRadarModel.inGimbal(p.x - own.x, p.y - own.y, p.z - own.z, nose.x, nose.y, nose.z);
    }

    public void release(ServerLevel sl, BlockPos worldPosition, long myId) {
        dropVirtual(sl, worldPosition, myId);
        releaseReal(sl, myId);
        virtualTracks.clear();
        heldTarget = 0L;
        AcmRadarPicture.remove(sl, myId);
    }
}
