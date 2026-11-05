package com.yourname.radaraddon.eventveh;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PL-010 活动实例船 id 的瞬态索引（VMod 放出的全部船）。由 {@link EventVehSavedData} 读档/改动时重建；停服清空。
 * 只用于本功能（单实例、锚船不能是活动车）；用户 11-03 定不拦截其他系统（船坞/回收/保险照常）。
 * 纯 Java，顶层类。
 */
public final class EventVehIndex {

    private static final Set<Long> IDS = ConcurrentHashMap.newKeySet();

    private EventVehIndex() {}

    public static boolean isEventShip(long shipId) {
        return shipId > 0L && IDS.contains(shipId);
    }

    public static void add(long shipId) {
        if (shipId > 0L) IDS.add(shipId);
    }

    public static void addAll(Collection<Long> ids) {
        if (ids == null) return;
        for (Long id : ids) if (id != null) add(id);
    }

    public static void remove(long shipId) {
        IDS.remove(shipId);
    }

    public static void removeAll(Collection<Long> ids) {
        if (ids == null) return;
        for (Long id : ids) if (id != null) IDS.remove(id);
    }

    public static int size() {
        return IDS.size();
    }

    public static void clear() {
        IDS.clear();
    }
}
