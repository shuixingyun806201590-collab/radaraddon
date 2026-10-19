package com.yourname.radaraddon.aps;

import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ECS 交战簿。台址是维度加方块坐标，不用会截断的全局打包长整型。
 * 航迹身份是威胁 UUID。目标从世界上消失不是击杀回执。
 * 台账按台分开，但“是否已有拦截弹在打这枚威胁”按维度全局查，同船两台不重复发射。
 */
public final class EcsEngageBook {

    /** 维度名加台块坐标。相等性用这三个整数，不经 {@code BlockPos.asLong()}。 */
    public record Station(String dimension, int x, int y, int z) {}

    private static final Map<Station, Map<UUID, ApsEngagement>> BY_STATION = new ConcurrentHashMap<>();

    /** 失联行从标记失联起保留这么久（拦截弹仍活着时继续保留）。 */
    public static final long LOST_HOLD_MS = 4000L;
    /** 拦截弹飞行上限：超过后即使拦截弹所在区段未加载、无法确认死活，也不再算在飞。 */
    public static final long MAX_FLIGHT_MS = 60000L;

    private EcsEngageBook() {}

    public static Station station(String dimension, BlockPos pos) {
        return new Station(dimension == null ? "" : dimension, pos.getX(), pos.getY(), pos.getZ());
    }

    public static Map<UUID, ApsEngagement> view(Station station) {
        return BY_STATION.computeIfAbsent(station, k -> new ConcurrentHashMap<>());
    }

    /** 已发射或已分配，且没超过飞行上限。 */
    public static boolean live(ApsEngagement e, long nowMs) {
        if (e == null) return false;
        if (e.status() != ApsEngStatus.LAUNCHED && e.status() != ApsEngStatus.ASSIGNED) return false;
        return nowMs - e.launchedAtMs() <= MAX_FLIGHT_MS;
    }

    /**
     * 同维度任一台是否已有在飞拦截弹打这枚威胁。
     * @return 正在交战的台；{@code null} 表示没人在打。
     */
    public static Station engagedBy(String dimension, UUID threatId, long nowMs) {
        if (threatId == null) return null;
        String dim = dimension == null ? "" : dimension;
        for (Map.Entry<Station, Map<UUID, ApsEngagement>> en : BY_STATION.entrySet()) {
            if (!dim.equals(en.getKey().dimension())) continue;
            if (live(en.getValue().get(threatId), nowMs)) return en.getKey();
        }
        return null;
    }

    /** 失联行是否到期：从标记失联起超过保留期，且拦截弹已不在飞。 */
    public static boolean lostExpired(ApsEngagement e, boolean interceptorAlive, long nowMs) {
        return e != null && e.status() == ApsEngStatus.LOST && !interceptorAlive
                && nowMs - e.statusAtMs() > LOST_HOLD_MS;
    }

    public static void clearStation(Station station) {
        if (station != null) BY_STATION.remove(station);
    }

    public static void clearDimension(String dimension) {
        if (dimension == null) return;
        BY_STATION.keySet().removeIf(s -> dimension.equals(s.dimension()));
    }

    public static void clearAll() {
        BY_STATION.clear();
    }

    /**
     * 实体不在或已死时的下一状态。已发射或已分配改为失联，其余删行。
     * @return 替换状态；{@code null} 表示删掉这行。不会返回 {@link ApsEngStatus#KILL}。
     */
    public static ApsEngStatus absent(ApsEngStatus status) {
        if (status == ApsEngStatus.LAUNCHED || status == ApsEngStatus.ASSIGNED) return ApsEngStatus.LOST;
        return null;
    }
}
