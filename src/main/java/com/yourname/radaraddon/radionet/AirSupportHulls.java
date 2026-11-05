package com.yourname.radaraddon.radionet;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 在役的玩家召唤队友机船号（PL-014 R6）。零依赖，供近防炮/舰船 AI 敌我判定查询：队友机虽是 TAOV AI（黑板友好），
 * 玩家方的防空按"玩家自己的飞机"判它（同网 IFF / 同队不打，其余照玩家载具规则），而不是一刀切当玩家方 AI 豁免。顶层类。
 */
public final class AirSupportHulls {

    private static final Set<Long> HULLS = ConcurrentHashMap.newKeySet();

    private AirSupportHulls() {}

    public static boolean contains(long shipId) {
        return shipId > 0L && HULLS.contains(shipId);
    }

    static void add(long shipId) {
        if (shipId > 0L) HULLS.add(shipId);
    }

    static void remove(long shipId) {
        HULLS.remove(shipId);
    }

    static void clear() {
        HULLS.clear();
    }
}
