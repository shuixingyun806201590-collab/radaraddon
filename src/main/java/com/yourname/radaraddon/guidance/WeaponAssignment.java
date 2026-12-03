package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamSalvoCoordinator;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 发射瞬间：空间近邻找锁 → 写 Track + GuidanceContract。
 */
public final class WeaponAssignment {

    /** 发射找锁最大距离（格） */
    public static final double LOCK_RANGE = 96.0;
    public static final double LOCK_RANGE_SQ = LOCK_RANGE * LOCK_RANGE;

    private WeaponAssignment() {}

    @Nullable
    public static WeaponLockHit findNearestLock(ServerLevel level, Vec3 origin) {
        if (level == null || origin == null || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        // EO pods no longer hand their track to nearby launches (EO-R1): only fire-control radars within LOCK_RANGE.
        double best = Double.MAX_VALUE;
        WeaponLockHit hit = null;

        for (var entry : RadarRegistry.getTrackingRadars(level).entrySet()) {
            BlockPos bpos = entry.getKey();
            long shipId = entry.getValue();
            if (shipId == 0L) continue;
            Vec3 wp = VsShipCache.getBlockWorldPos(level, bpos);
            double d = origin.distanceToSqr(wp);
            if (d >= LOCK_RANGE_SQ || d >= best) continue;

            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, bpos);
            GuidanceMode mode = GuidanceMode.PROPORTIONAL;
            BlockPos armEmitter = null;
            TrackFileSource src = TrackFileSource.TRACKING_RADAR;
            boolean valid = false;

            if (TrackingRadarBlockEntity.of(be) instanceof TrackingRadarBlockEntity radar) {
                if (radar.isPowered() && radar.isLocked() && radar.getLockedShipId() == shipId) {
                    valid = true;
                    mode = radar.getGuidanceMode();
                    if (radar.getRadarSourceIds().contains(shipId)) {
                        armEmitter = radar.getRadarSourceEmitter(shipId);
                        if (armEmitter == null) {
                            armEmitter = AntiRadiationHelper.resolveEmitterPos(level, shipId, bpos);
                        }
                    }
                }
            } else if (be instanceof AirborneRadarBlockEntity ar) {
                var observation = ar.getRadarObservation(shipId);
                if (ar.isRfReady() && ar.getRadarLockedShipIds().contains(shipId)
                        && observation != null && observation.stable()) {
                    valid = true;
                    mode = ar.getGuidanceMode();
                    src = TrackFileSource.AIRBORNE_RADAR;
                    armEmitter = ar.getRadarSourceEmitter(shipId);
                    if (armEmitter == null) {
                        armEmitter = AntiRadiationHelper.resolveEmitterPos(level, shipId, bpos);
                    }
                }
            } else if (be instanceof SonarBlockEntity sonar) {
                if (sonar.isPowered() && sonar.isLocked() && sonar.getLockedShipId() == shipId) {
                    valid = true;
                    src = TrackFileSource.SONAR;
                }
            } else if (be instanceof AIMissileBlockEntity launcher) {
                if (launcher.locksShip(shipId)) {
                    valid = true;
                    src = TrackFileSource.AI_CONTROLLER;
                }
            } else if (be instanceof LaserTargetingPodBlockEntity pod) {
                if (pod.isLasing() && pod.getLockedShipId() == shipId) {
                    valid = true;
                    src = TrackFileSource.LASER_POD;
                }
            }

            if (valid) {
                best = d;
                hit = new WeaponLockHit(shipId, mode, armEmitter, src == TrackFileSource.LASER_POD,
                        src, bpos.immutable());
            }
        }

        return hit;
    }

    /** 玩家 /vs2lock 近距交接 */
    @Nullable
    public static WeaponLockHit findPlayerLock(ServerLevel level, Entity missile, double range) {
        Player nearest = null;
        double best = range * range;
        Vec3 pos = missile.position();
        for (Player p : level.players()) {
            if (!p.getPersistentData().contains("locked_ship")) continue;
            double d = p.distanceToSqr(pos);
            if (d < best) {
                best = d;
                nearest = p;
            }
        }
        if (nearest == null) return null;
        long shipId = nearest.getPersistentData().getLong("locked_ship");
        if (shipId == 0L) return null;
        return new WeaponLockHit(shipId, GuidanceMode.PROPORTIONAL, null, false,
                TrackFileSource.PLAYER_LOCK, nearest.blockPosition());
    }

    /**
     * 完整分配：建航迹 + 合同 + 写入实体 NBT。
     * @return shipId；失败 0
     */
    public static long assign(ServerLevel level, Entity missile, @Nullable WeaponLockHit hit) {
        if (level == null || missile == null || hit == null || hit.shipId() == 0L) return 0L;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(missile)) return 0L;

        boolean useArm = hit.armEmitter() != null && AntiRadiationHelper.isArmCapable(missile);
        var observation = useArm ? null : RadarGuidanceLink.bindLaunch(level, missile, hit);
        if (!useArm && RadarGuidanceLink.bound(missile) && (observation == null || !observation.stable())) return 0L;

        Vec3 pos = Vec3.ZERO;
        Vec3 vel = Vec3.ZERO;
        double dx = 10, dy = 10, dz = 10;
        var cached = observation == null ? VsShipCache.get(level, hit.shipId()) : java.util.Optional.<VsShipCache.CachedShip>empty();
        if (observation != null) {
            pos = RadarGuidanceLink.position(observation);
            vel = RadarGuidanceLink.velocity(observation);
        } else if (cached.isPresent()) {
            pos = cached.get().predictedPos(level.getGameTime());
            vel = cached.get().vel();
            dx = cached.get().dx();
            dy = cached.get().dy();
            dz = cached.get().dz();
        } else {
            var vt = VirtualTargetRegistry.getPos(level, hit.shipId());
            if (vt.isPresent()) pos = vt.get();
            else pos = missile.position().add(missile.getDeltaMovement().scale(40));
        }

        boolean radiating = hit.armEmitter() != null
                && EmitterWatch.isRadiating(level, hit.armEmitter());
        TrackFileSnap track = TrackFile.upsertShip(level, hit.shipId(), hit.source(),
                pos, vel, dx, dy, dz, useArm ? hit.armEmitter() : null,
                useArm && (radiating || hit.armEmitter() != null),
                hit.laserIllum());
        if (track == null) return 0L;

        GuidanceContractSpec spec = GuidanceContract.fromGuidanceMode(
                track.trackId(), hit.shipId(), hit.mode(),
                useArm, useArm ? hit.armEmitter() : null, hit.laserIllum());
        GuidanceContract.applyToEntity(missile, spec);
        if (observation != null) RadarGuidanceLink.writeAim(missile, observation);
        AamKind kind = AamKind.fromEntity(missile);
        if (kind.isAam()) {
            kind.tag(missile);
            AamSalvoCoordinator.assign(level, missile, hit.shipId());
        }
        return hit.shipId();
    }

    public static long assignFromRadarNear(ServerLevel level, Entity missile) {
        WeaponLockHit hit = RadarGuidanceLink.pendingLaunch();
        if (hit == null) hit = findNearestLock(level, missile.position());
        if (hit == null) {
            hit = findPlayerLock(level, missile, 10.0);
        }
        return assign(level, missile, hit);
    }
}
