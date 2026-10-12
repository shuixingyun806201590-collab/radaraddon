package com.yourname.radaraddon.ew;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 地面电子战罩：球心在站世界坐标。独立 map，不要塞进 {@code JammingRegistry.VICTIMS}
 *（那边 {@code jammerShipId==0} 会直接 return，且会误伤舰载搜索）。
 */
public final class GroundEwIndex {
    public static final double DOME_M = 480.0;
    public static final double BURN_THROUGH_M = 80.0;

    private static final Map<ResourceKey<Level>, Map<Long, GroundEwSpot>> BY_DIM = new ConcurrentHashMap<>();

    private GroundEwIndex() {}

    public static void upsert(ServerLevel sl, BlockPos pos, Vec3 world, int iffCode, long shipId) {
        if (sl == null || pos == null || world == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        Map<Long, GroundEwSpot> map = BY_DIM.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>());
        map.put(pos.asLong(), new GroundEwSpot(pos, world, iffCode, shipId));
    }

    public static void remove(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return;
        Map<Long, GroundEwSpot> map = BY_DIM.get(sl.dimension());
        if (map != null) map.remove(pos.asLong());
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) BY_DIM.remove(dim);
    }

    /**
     * 机载搜索/火控/僚机机头雷达在罩内且未被同码豁免、未被烧穿 → 致盲。
     * {@code victimShipId} 是<b>被干扰的飞机平台</b>，不是接触目标。
     */
    public static boolean isAirJammed(ServerLevel sl, Vec3 radarWorldPos, long victimShipId) {
        if (sl == null || radarWorldPos == null) return false;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
        if (AiGroundEwIndex.isJammed(sl, victimShipId, radarWorldPos)) return true;
        Map<Long, GroundEwSpot> map = BY_DIM.get(sl.dimension());
        if (map == null || map.isEmpty()) return false;
        int platIff = IffRegistry.get(sl, victimShipId);
        for (GroundEwSpot spot : map.values()) {
            if (spot == null || spot.world == null) continue;
            double d = radarWorldPos.distanceTo(spot.world);
            if (d > DOME_M) continue;
            if (d < BURN_THROUGH_M) continue;
            if (victimShipId != 0L && victimShipId == spot.shipId) continue;
            if (spot.iffCode != 0 && platIff == spot.iffCode) continue;
            return true;
        }
        return false;
    }

    public static Collection<GroundEwSpot> all(ServerLevel sl) {
        if (sl == null) return List.of();
        Map<Long, GroundEwSpot> map = BY_DIM.get(sl.dimension());
        if (map == null || map.isEmpty()) return List.of();
        return new ArrayList<>(map.values());
    }
}
