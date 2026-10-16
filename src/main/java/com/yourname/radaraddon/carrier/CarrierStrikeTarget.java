package com.yourname.radaraddon.carrier;

import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;

/**
 * 从附近火控雷达锁定解析出击坐标（不做敌我判定）。
 */
public final class CarrierStrikeTarget {

    /** 指挥台附近搜锁半径（格） */
    public static final double RADAR_SEARCH = 96.0;

    public record Resolved(long targetId, Vec3 pos, String source) {}

    private CarrierStrikeTarget() {}

    public static Optional<Resolved> fromNearbyTrackingLock(ServerLevel level, BlockPos carrierPos) {
        Vec3 carrierWorld = VsShipCache.getBlockWorldPos(level, carrierPos);
        long carrierShip = 0;
        Object own = VS2ReflectionHelper.getShipManagingPos(level, carrierPos);
        if (own != null) carrierShip = VS2ReflectionHelper.getShipId(own);

        long bestLockId = 0;
        BlockPos bestRadar = null;
        double bestDist = RADAR_SEARCH * RADAR_SEARCH;

        // 1) 已注册跟踪雷达
        Map<BlockPos, Long> map = RadarRegistry.getTrackingRadars(level);
        for (var e : map.entrySet()) {
            long lockId = e.getValue() == null ? 0 : e.getValue();
            if (lockId == 0) continue;
            if (!isEligibleRadar(level, e.getKey(), carrierShip, carrierWorld)) continue;
            double d = VsShipCache.getBlockWorldPos(level, e.getKey()).distanceToSqr(carrierWorld);
            if (d < bestDist) {
                bestDist = d;
                bestLockId = lockId;
                bestRadar = e.getKey();
            }
        }

        // 2) 附近已加载区块里已存在的 TrackingRadar BE（防注册漏）。
        // 原先按 4 格步长逐点 getBlockEntity：只覆盖 1/64 的格子、会补建 BE、未加载区块会被同步加载。
        int r = (int) Math.ceil(RADAR_SEARCH);
        final long ownShip = carrierShip;
        final long[] bestLock = {bestLockId};
        final BlockPos[] bestPos = {bestRadar};
        final double[] best = {bestDist};
        ExistingBlockEntities.forEachBox(level,
                carrierPos.getX() - r, carrierPos.getY() - 8, carrierPos.getZ() - r,
                carrierPos.getX() + r, carrierPos.getY() + 16, carrierPos.getZ() + r,
                be -> {
                    if (!(be instanceof TrackingRadarBlockEntity tr)) return;
                    if (!tr.isLocked()) return;
                    long lockId = tr.getLockedShipId();
                    if (lockId == 0) return;
                    BlockPos at = tr.getBlockPos().immutable();
                    if (!isEligibleRadar(level, at, ownShip, carrierWorld)) return;
                    double d = VsShipCache.getBlockWorldPos(level, at).distanceToSqr(carrierWorld);
                    if (d < best[0]) {
                        best[0] = d;
                        bestLock[0] = lockId;
                        bestPos[0] = at;
                    }
                });
        bestLockId = bestLock[0];
        bestRadar = bestPos[0];

        if (bestLockId == 0 || bestRadar == null) return Optional.empty();
        final long lockId = bestLockId;
        final BlockPos radarPos = bestRadar;
        Optional<Vec3> posOpt = resolvePos(level, lockId);
        if (posOpt.isEmpty()) return Optional.empty();
        String src = "火控@" + radarPos.getX() + "," + radarPos.getY() + "," + radarPos.getZ();
        return Optional.of(new Resolved(lockId, posOpt.get(), src));
    }

    private static boolean isEligibleRadar(ServerLevel level, BlockPos radarPos,
                                           long carrierShipId, Vec3 carrierWorld) {
        Vec3 rw = VsShipCache.getBlockWorldPos(level, radarPos);
        if (rw.distanceToSqr(carrierWorld) > RADAR_SEARCH * RADAR_SEARCH) return false;
        if (carrierShipId != 0) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, radarPos);
            long sid = ship == null ? 0 : VS2ReflectionHelper.getShipId(ship);
            return sid == carrierShipId;
        }
        return true;
    }

    public static Optional<Vec3> resolvePos(ServerLevel level, long targetId) {
        var ship = VsShipCache.get(level, targetId);
        if (ship.isPresent()) return Optional.of(ship.get().pos());
        var vir = VirtualTargetRegistry.get(level, targetId);
        if (vir.isPresent()) return Optional.of(vir.get().worldPos());
        var ghost = GhostAircraftRegistry.get(level, targetId);
        if (ghost.isPresent()) return Optional.of(ghost.get().pos());
        return Optional.empty();
    }
}
