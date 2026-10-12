package com.yourname.radaraddon;

import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 敌我识别码：各舰输入同一 4 位数字即视为友军。
 * 由搜索/火控雷达「IFF 绑定」写入；按舰船 ID 广播，扫描时服务端比对。
 */
public final class IffRegistry {

    public static final int CODE_MIN = 0;
    public static final int CODE_MAX = 9999;

    private static final Map<ResourceKey<Level>, Map<Long, Integer>> BY_SHIP = new ConcurrentHashMap<>();

    private IffRegistry() {}

    public static int clamp(int code) {
        if (code < CODE_MIN) return CODE_MIN;
        return Math.min(CODE_MAX, code);
    }

    /** code==0 表示清除本舰 IFF */
    public static void set(ServerLevel level, long shipId, int code) {
        if (level == null || shipId == 0L) return;
        code = clamp(code);
        Map<Long, Integer> map = BY_SHIP.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        if (code == 0) {
            map.remove(shipId);
        } else {
            map.put(shipId, code);
        }
    }

    public static int get(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L) return 0;
        Map<Long, Integer> map = BY_SHIP.get(level.dimension());
        if (map == null) return 0;
        return map.getOrDefault(shipId, 0);
    }

    /** 双方均设非零码且相同，或 TAOV 本队雇佣/友军 AI → 友军 */
    public static boolean isFriend(ServerLevel level, long ownShipId, long otherShipId) {
        if (ownShipId == 0L || otherShipId == 0L || ownShipId == otherShipId) return false;
        int a = get(level, ownShipId);
        int b = get(level, otherShipId);
        if (a != 0 && a == b) return true;
        return TaovAllyIff.isAlly(level, ownShipId, otherShipId);
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) BY_SHIP.remove(dim);
    }
}
