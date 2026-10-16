package com.yourname.radaraddon.bench;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * W3：DsFireGate 成功分支的计数钩子。只在基准 FIGHT 阶段 arm，且只数本轮基准船打出的；
 * 其余时候 {@link #inc} 直接返回。纯类（无 Minecraft 依赖），停服时 {@link #clear}。
 */
public final class BenchShotCounter {
    private static volatile boolean armed;
    private static final Set<Long> SHOOTERS = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger AGM = new AtomicInteger();
    private static final AtomicInteger LITTLE_BOMB = new AtomicInteger();

    private BenchShotCounter() {}

    /** FIGHT 开始：清零并只认这些船 id。 */
    public static void arm(Collection<Long> benchShipIds) {
        armed = false;
        SHOOTERS.clear();
        AGM.set(0);
        LITTLE_BOMB.set(0);
        if (benchShipIds != null) {
            for (Long id : benchShipIds) {
                if (id != null && id != 0L) SHOOTERS.add(id);
            }
        }
        armed = true;
    }

    /** FIGHT 结束：停止计数，保留数值供写行。 */
    public static void disarm() {
        armed = false;
    }

    public static void clear() {
        armed = false;
        SHOOTERS.clear();
        AGM.set(0);
        LITTLE_BOMB.set(0);
    }

    public static boolean armed() {
        return armed;
    }

    public static void inc(BenchShotKind kind, long shooterShipId) {
        if (!armed || kind == null || shooterShipId == 0L) return;
        if (!SHOOTERS.contains(shooterShipId)) return;
        if (kind == BenchShotKind.AGM_GATE) AGM.incrementAndGet();
        else if (kind == BenchShotKind.LITTLE_BOMB_GATE) LITTLE_BOMB.incrementAndGet();
    }

    /** 给 {@code return expr;} 形式的成功出口用：成功才计数，原样返回 fired。 */
    public static boolean pass(BenchShotKind kind, long shooterShipId, boolean fired) {
        if (fired) inc(kind, shooterShipId);
        return fired;
    }

    public static int agmGate() { return AGM.get(); }
    public static int littleBombGate() { return LITTLE_BOMB.get(); }
}
