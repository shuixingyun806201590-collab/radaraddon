package com.yourname.radaraddon.bench;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * PL-008 A0：空空弹发射钩子的开关与收件箱。只在基准 FIGHT 阶段 arm，且只收本轮基准船打出的
 * （发射船未知的先收下，由 BenchRunner 取走时再按 NBT 判）。其余时候 {@link #offer} 直接返回。
 * 纯类（无 Minecraft 依赖），停服/会话结束时 {@link #clear}。
 * 另管本轮基准船禁火窗口（SETTLE + 解冻后若干拍）。
 */
public final class BenchAcmGate {
    /** 收件箱上限：一拍里不可能有这么多空空弹，超出说明没人在取，直接丢。 */
    public static final int MAX_QUEUE = 1024;
    /** SETTLE 全程 + 解冻后再压 40 拍，避免 10s 解冻瞬间对射。 */
    public static final int HOLD_AFTER_UNFREEZE = 40;
    private static volatile boolean armed;
    private static volatile boolean weaponsHeld;
    private static final Set<Long> SHIPS = ConcurrentHashMap.newKeySet();
    private static final ConcurrentLinkedQueue<BenchAcmLaunch> QUEUE = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger SIZE = new AtomicInteger();

    private BenchAcmGate() {}

    /** 生成后立刻登记，SETTLE 期间也能按船禁火。 */
    public static void watch(long shipId) {
        if (shipId != 0L) SHIPS.add(shipId);
    }

    public static void holdWeapons(boolean on) {
        weaponsHeld = on;
    }

    public static boolean holdWeapons() {
        return weaponsHeld;
    }

    /** 本轮基准船在禁火窗口内：挂架/机炮都不应打。 */
    public static boolean holdWeapons(long shipId) {
        return weaponsHeld && shipId != 0L && SHIPS.contains(shipId);
    }

    /** FIGHT 开始：清空并只认这些船 id。禁火窗口由 {@link #holdWeapons(boolean)} 单独收。 */
    public static void arm(Collection<Long> benchShipIds) {
        armed = false;
        SHIPS.clear();
        QUEUE.clear();
        SIZE.set(0);
        if (benchShipIds != null) {
            for (Long id : benchShipIds) {
                if (id != null && id != 0L) SHIPS.add(id);
            }
        }
        armed = true;
    }

    /** FIGHT 结束：停止收件；已收下的仍可 {@link #drain}。 */
    public static void disarm() {
        armed = false;
    }

    public static void clear() {
        armed = false;
        weaponsHeld = false;
        SHIPS.clear();
        QUEUE.clear();
        SIZE.set(0);
    }

    /** 钩子第一行用：没 arm 就什么都不做。 */
    public static boolean armed() {
        return armed;
    }

    public static boolean watches(long shipId) {
        return shipId != 0L && SHIPS.contains(shipId);
    }

    /** 收下一枚弹。发射船已知且不是本轮基准船 → 不收。返回是否收下。 */
    public static boolean offer(BenchAcmLaunch launch) {
        if (!armed || launch == null || launch.missileId() == null || launch.missileId().isEmpty()) return false;
        if (launch.launcherShip() != 0L && !SHIPS.contains(launch.launcherShip())) return false;
        if (SIZE.get() >= MAX_QUEUE) return false;
        QUEUE.add(launch);
        SIZE.incrementAndGet();
        return true;
    }

    public static List<BenchAcmLaunch> drain() {
        List<BenchAcmLaunch> out = new ArrayList<>();
        BenchAcmLaunch l;
        while ((l = QUEUE.poll()) != null) {
            SIZE.decrementAndGet();
            out.add(l);
        }
        return out;
    }
}
