package com.yourname.radaraddon.ship;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 物理线程可读：AI 直升机脉冲后，{@code AIAirForceInducer.wm} 不再按前向速度把偏航打成 0。
 */
public final class HeliAirHover {

    private static final ConcurrentHashMap<Long, Long> UNTIL = new ConcurrentHashMap<>();
    private static volatile Method cachedGetId;

    private HeliAirHover() {}

    public static void pulse(long shipId) {
        if (shipId <= 0L) {
            return;
        }
        UNTIL.put(shipId, System.currentTimeMillis() + 400L);
    }

    public static boolean anyLive() {
        long now = System.currentTimeMillis();
        for (Long until : UNTIL.values()) {
            if (until != null && until >= now) {
                return true;
            }
        }
        return false;
    }

    public static boolean allows(Object ship) {
        long id = shipId(ship);
        if (id <= 0L) {
            return false;
        }
        Long until = UNTIL.get(id);
        if (until == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (until < now) {
            UNTIL.remove(id, until);
            return false;
        }
        return true;
    }

    public static void noteOmega(double orig, double used) {
    }

    private static long shipId(Object ship) {
        if (ship == null) {
            return 0L;
        }
        try {
            Method m = cachedGetId;
            if (m == null) {
                m = ship.getClass().getMethod("getId");
                cachedGetId = m;
            }
            Object raw = m.invoke(ship);
            if (raw instanceof Number num) {
                return num.longValue();
            }
        } catch (Throwable ignored) {
        }
        return 0L;
    }
}
