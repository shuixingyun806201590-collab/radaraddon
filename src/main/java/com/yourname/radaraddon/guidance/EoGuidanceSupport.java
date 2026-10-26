package com.yourname.radaraddon.guidance;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * AR-1b 光电头瞄锁支援半主动雷达弹（纯计算，不碰 MC 类型）。
 * <p>
 * 机载雷达控制台持有光电头瞄锁时，每 5 tick 登记「本机（发射舰）→ 目标」的光电跟踪；
 * 半主动导引头把它当作照射源的替代：由光电吊舱持续跟踪目标、经机载数据链把目标位置送给弹。
 * 只认同一架飞机发射的弹（或发射舰未知的弹），别人的半主动弹不能借这条光电跟踪。
 * 不发射频：不进 {@code RadarRegistry} / {@code SensorIlluminateIndex}，被锁目标的 RWR 不报锁定/照射。
 */
public final class EoGuidanceSupport {
    /** 登记有效期（tick）。控制台每 5 tick 刷新，丢锁后最多 1 s 内失效。 */
    public static final int TTL_TICKS = 20;

    /** "维度|目标" → (支援的发射舰 → 最近一次登记 tick)。 */
    private static final Map<String, Map<Long, Long>> SUPPORT = new HashMap<>();

    private EoGuidanceSupport() {}

    private static String key(String dim, long target) {
        return dim + "|" + target;
    }

    public static synchronized void publish(String dim, long target, long launcherShip, long tick) {
        if (dim == null || target == 0L) return;
        SUPPORT.computeIfAbsent(key(dim, target), k -> new HashMap<>()).put(launcherShip, tick);
    }

    public static synchronized void withdraw(String dim, long target, long launcherShip) {
        if (dim == null) return;
        Map<Long, Long> m = SUPPORT.get(key(dim, target));
        if (m == null) return;
        m.remove(launcherShip);
        if (m.isEmpty()) SUPPORT.remove(key(dim, target));
    }

    /**
     * @param missileLauncher 弹的发射舰（0 = 未知，接受任何本维度的光电支援）
     */
    public static synchronized boolean supports(String dim, long target, long missileLauncher, long now) {
        if (dim == null || target == 0L) return false;
        Map<Long, Long> m = SUPPORT.get(key(dim, target));
        if (m == null) return false;
        Iterator<Map.Entry<Long, Long>> it = m.entrySet().iterator();
        boolean ok = false;
        while (it.hasNext()) {
            Map.Entry<Long, Long> e = it.next();
            long age = now - e.getValue();
            if (age < 0 || age > TTL_TICKS) {
                it.remove();
                continue;
            }
            if (missileLauncher == 0L || e.getKey() == 0L || e.getKey() == missileLauncher) ok = true;
        }
        if (m.isEmpty()) SUPPORT.remove(key(dim, target));
        return ok;
    }

    /** 停服 / 换存档。 */
    public static synchronized void clear() {
        SUPPORT.clear();
    }
}
