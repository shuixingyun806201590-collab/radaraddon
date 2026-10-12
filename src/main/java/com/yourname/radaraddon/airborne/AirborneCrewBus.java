package com.yourname.radaraddon.airborne;

import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.firecontrol.BombReleaseResult;
import com.yourname.radaraddon.radar.ScanContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 同船机组总线：至多 1 个机载雷达 + 1 个机载火控。服务端权威。
 */
public final class AirborneCrewBus {

    private static final Map<Long, BlockPos> RADAR = new ConcurrentHashMap<>();
    private static final Map<Long, BlockPos> FCR = new ConcurrentHashMap<>();

    private AirborneCrewBus() {}

    public static void touchRadar(ServerLevel sl, long shipId, BlockPos pos) {
        if (sl == null || shipId == 0L || pos == null) return;
        BlockPos key = pos.immutable();
        BlockPos cur = RADAR.get(shipId);
        if (cur != null && !cur.equals(key)) {
            BlockEntity be = sl.getBlockEntity(cur);
            if (be instanceof AirborneRadarBlockEntity) return;
        }
        RADAR.put(shipId, key);
    }

    public static void touchFcr(ServerLevel sl, long shipId, BlockPos pos) {
        if (sl == null || shipId == 0L || pos == null) return;
        BlockPos key = pos.immutable();
        BlockPos cur = FCR.get(shipId);
        if (cur != null && !cur.equals(key)) {
            BlockEntity be = sl.getBlockEntity(cur);
            if (be instanceof AirborneFcrBlockEntity) return;
        }
        FCR.put(shipId, key);
    }

    public static void forgetRadar(BlockPos pos) {
        if (pos == null) return;
        RADAR.entrySet().removeIf(e -> pos.equals(e.getValue()));
    }

    public static void forgetFcr(BlockPos pos) {
        if (pos == null) return;
        FCR.entrySet().removeIf(e -> pos.equals(e.getValue()));
    }

    @Nullable
    public static BlockPos radarOf(long shipId) {
        return shipId == 0L ? null : RADAR.get(shipId);
    }

    @Nullable
    public static BlockPos fcrOf(long shipId) {
        return shipId == 0L ? null : FCR.get(shipId);
    }

    @Nullable
    public static AirborneRadarBlockEntity findRadar(ServerLevel sl, BlockPos from) {
        if (sl == null || from == null) return null;
        long sid = ScanContext.ownShipId(sl, from);
        BlockPos rp = radarOf(sid);
        if (rp == null) return null;
        BlockEntity be = sl.getBlockEntity(rp);
        return be instanceof AirborneRadarBlockEntity radar ? radar : null;
    }

    @Nullable
    public static AirborneFcrBlockEntity findFcr(ServerLevel sl, BlockPos from) {
        if (sl == null || from == null) return null;
        long sid = ScanContext.ownShipId(sl, from);
        BlockPos fp = fcrOf(sid);
        if (fp == null) return null;
        BlockEntity be = sl.getBlockEntity(fp);
        return be instanceof AirborneFcrBlockEntity fcr ? fcr : null;
    }

    /** 吊舱锁舰：若操作者是同船武器官，写入反喊。 */
    public static void onPodLockShip(ServerLevel sl, BlockPos podPos, long shipId) {
        AirborneFcrBlockEntity fcr = findFcr(sl, podPos);
        if (fcr == null || shipId == 0L) return;
        fcr.designateFromEo(sl, shipId, null);
    }

    /** 吊舱照射地点：装定 GPS。 */
    public static void onPodLasePoint(ServerLevel sl, BlockPos podPos, Vec3 worldPoint) {
        AirborneFcrBlockEntity fcr = findFcr(sl, podPos);
        if (fcr == null || worldPoint == null) return;
        fcr.designateFromEo(sl, 0L, worldPoint);
    }

    public static BombReleaseResult ccrpOf(AirborneFcrBlockEntity fcr) {
        return fcr != null ? fcr.lastCcrp() : BombReleaseResult.empty();
    }

    private static final Map<java.util.UUID, BlockPos> ENTITY_RADAR = new ConcurrentHashMap<>();
    private static final Map<java.util.UUID, BlockPos> ENTITY_FCR = new ConcurrentHashMap<>();

    public static void touchRadarEntity(java.util.UUID entityId, BlockPos local) {
        if (entityId == null || local == null) return;
        ENTITY_RADAR.put(entityId, local.immutable());
    }

    public static void touchFcrEntity(java.util.UUID entityId, BlockPos local) {
        if (entityId == null || local == null) return;
        ENTITY_FCR.put(entityId, local.immutable());
    }

    public static void forgetEntity(java.util.UUID entityId) {
        if (entityId == null) return;
        ENTITY_RADAR.remove(entityId);
        ENTITY_FCR.remove(entityId);
    }

    @Nullable
    public static BlockPos fcrLocalOfEntity(java.util.UUID entityId) {
        return entityId == null ? null : ENTITY_FCR.get(entityId);
    }

    @Nullable
    public static BlockPos radarLocalOfEntity(java.util.UUID entityId) {
        return entityId == null ? null : ENTITY_RADAR.get(entityId);
    }
}
