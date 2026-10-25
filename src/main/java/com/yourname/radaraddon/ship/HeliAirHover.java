package com.yourname.radaraddon.ship;

import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 物理线程可读：AI 直升机脉冲后，这艘直升机的 {@code AIAirForceInducer.wm} 不再按前向速度把偏航打成 0。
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

    /**
     * 物理线程按船判断（{@code IPhysObject.getId()} = VS 船号）。10-25 前用全局 {@code anyLive}：任一直升机脉冲，
     * 所有固定翼的 wm 也被放开（TK-006 疑点 b）。
     */
    public static boolean allowsId(long id) {
        if (id <= 0L) {
            return false;
        }
        Long until = UNTIL.get(id);
        if (until == null) {
            return false;
        }
        if (until < System.currentTimeMillis()) {
            UNTIL.remove(id, until);
            return false;
        }
        return true;
    }

    public static boolean allows(Object ship) {
        return allowsId(shipId(ship));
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
