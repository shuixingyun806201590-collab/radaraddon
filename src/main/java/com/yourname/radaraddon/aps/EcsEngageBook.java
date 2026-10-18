package com.yourname.radaraddon.aps;

import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ECS 交战簿。台址是维度加方块坐标，不用会截断的全局打包长整型。
 * 航迹身份是威胁 UUID。目标从世界上消失不是击杀回执。
 */
public final class EcsEngageBook {

    /** 维度名加台块坐标。相等性用这三个整数，不经 {@code BlockPos.asLong()}。 */
    public record Station(String dimension, int x, int y, int z) {}

    private static final Map<Station, Map<UUID, ApsEngagement>> BY_STATION = new ConcurrentHashMap<>();

    private EcsEngageBook() {}

    public static Station station(String dimension, BlockPos pos) {
        return new Station(dimension == null ? "" : dimension, pos.getX(), pos.getY(), pos.getZ());
    }

    public static Map<UUID, ApsEngagement> view(Station station) {
        return BY_STATION.computeIfAbsent(station, k -> new ConcurrentHashMap<>());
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
