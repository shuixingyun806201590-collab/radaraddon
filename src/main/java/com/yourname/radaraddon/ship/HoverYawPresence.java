package com.yourname.radaraddon.ship;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 物理线程可读：船上有悬停转向器时，TAOV 战舰舵取消前向速度耦合。
 */
public final class HoverYawPresence {
    private static final ConcurrentHashMap<Long, AtomicInteger> COUNTS = new ConcurrentHashMap<>();
    private static volatile Method cachedGetId;

    private HoverYawPresence() {}

    public static void bind(long shipId) {
        if (shipId <= 0L) return;
        COUNTS.computeIfAbsent(shipId, id -> new AtomicInteger()).incrementAndGet();
    }

    public static void unbind(long shipId) {
        if (shipId <= 0L) return;
        COUNTS.compute(shipId, (id, n) -> {
            if (n == null) return null;
            return n.decrementAndGet() <= 0 ? null : n;
        });
    }

    public static boolean allows(Object ship) {
        long id = shipId(ship);
        if (id <= 0L) return false;
        AtomicInteger n = COUNTS.get(id);
        return n != null && n.get() > 0;
    }

    private static long shipId(Object ship) {
        if (ship == null) return 0L;
        try {
            Method m = cachedGetId;
            if (m == null) {
                m = ship.getClass().getMethod("getId");
                cachedGetId = m;
            }
            Object raw = m.invoke(ship);
            if (raw instanceof Number num) return num.longValue();
        } catch (Throwable ignored) {
        }
        return 0L;
    }
}
