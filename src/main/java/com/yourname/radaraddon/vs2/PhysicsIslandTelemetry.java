package com.yourname.radaraddon.vs2;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Krunch 岛级计时：在 native island preStep~postStep 外包 nanoTime。
 * bodyId→shipId 由 PhysShipImpl.applyQueuedForces 绑定。
 * <p>
 * 同岛多船时耗时共享；hottestShip 取该岛内已映射船中嫌疑分/施力最重者的近似。
 * 额外维护最热岛全部已映射船集合，供整簇冷静。
 */
public final class PhysicsIslandTelemetry {

    private static final ThreadLocal<Long> ISLAND_START = new ThreadLocal<>();
    private static final ThreadLocal<Integer> ISLAND_ID = new ThreadLocal<>();
    private static final ThreadLocal<Integer> ISLAND_BODIES = new ThreadLocal<>();
    private static final ThreadLocal<Long> WORLD_PRE_START = new ThreadLocal<>();

    private static final AtomicInteger islandCountMax = new AtomicInteger();
    private static final AtomicLong worldPreNs = new AtomicLong();
    private static final AtomicLong islandNsTotal = new AtomicLong();
    private static final AtomicLong islandNsMax = new AtomicLong();
    private static final AtomicInteger hottestIslandId = new AtomicInteger(-1);
    private static final AtomicLong hottestIslandShipId = new AtomicLong();
    private static final AtomicInteger bodyCountMax = new AtomicInteger();
    private static final AtomicInteger forceFlushHits = new AtomicInteger();

    /** bodyId → shipId（物理线程写入） */
    private static final Map<Integer, Long> BODY_TO_SHIP = new ConcurrentHashMap<>();
    /** 当前窗口最热岛上的全部已映射船 */
    private static final Set<Long> HOTTEST_ISLAND_SHIPS = ConcurrentHashMap.newKeySet();

    private static volatile Field fIslandId;
    private static volatile Method mGetBodies;
    private static volatile Method mBodiesSize;
    private static volatile Method mBodiesGetInt;
    private static volatile boolean reflectInit;

    private PhysicsIslandTelemetry() {}

    public static void bindBody(int bodyId, long shipId) {
        if (bodyId < 0 || shipId <= 0) return;
        BODY_TO_SHIP.put(bodyId, shipId);
    }

    public static void recordForceFlush() {
        forceFlushHits.incrementAndGet();
    }

    public static void beginWorldPreStep() {
        WORLD_PRE_START.set(System.nanoTime());
    }

    public static void endWorldPreStep(Object islandList) {
        Long t0 = WORLD_PRE_START.get();
        WORLD_PRE_START.remove();
        if (t0 != null) {
            worldPreNs.addAndGet(Math.max(0, System.nanoTime() - t0));
        }
        int n = listSize(islandList);
        if (n > 0) {
            islandCountMax.updateAndGet(prev -> Math.max(prev, n));
        }
    }

    public static void beginIsland(Object island) {
        ISLAND_START.set(System.nanoTime());
        ensureReflect();
        int id = -1;
        int bodies = 0;
        try {
            if (fIslandId != null) id = fIslandId.getInt(island);
            Object list = mGetBodies != null ? mGetBodies.invoke(island) : null;
            bodies = intListSize(list);
        } catch (Throwable ignored) {}
        ISLAND_ID.set(id);
        ISLAND_BODIES.set(bodies);
    }

    public static void endIsland(Object island) {
        Long t0 = ISLAND_START.get();
        ISLAND_START.remove();
        Integer idBox = ISLAND_ID.get();
        ISLAND_ID.remove();
        Integer bodiesBox = ISLAND_BODIES.get();
        ISLAND_BODIES.remove();
        if (t0 == null) return;
        long dt = Math.max(0, System.nanoTime() - t0);
        islandNsTotal.addAndGet(dt);
        int id = idBox == null ? -1 : idBox;
        int bodies = bodiesBox == null ? 0 : bodiesBox;
        bodyCountMax.updateAndGet(prev -> Math.max(prev, bodies));

        long prevMax;
        do {
            prevMax = islandNsMax.get();
            if (dt <= prevMax) break;
        } while (!islandNsMax.compareAndSet(prevMax, dt));
        if (dt >= islandNsMax.get()) {
            hottestIslandId.set(id);
            Set<Long> ships = collectIslandShips(island);
            HOTTEST_ISLAND_SHIPS.clear();
            HOTTEST_ISLAND_SHIPS.addAll(ships);
            hottestIslandShipId.set(pickDominantFrom(ships));
        }
    }

    private static Set<Long> collectIslandShips(Object island) {
        ensureReflect();
        Set<Long> out = ConcurrentHashMap.newKeySet();
        try {
            Object list = mGetBodies != null ? mGetBodies.invoke(island) : null;
            if (list == null) return out;
            int n = intListSize(list);
            for (int i = 0; i < n; i++) {
                int body = intListGet(list, i);
                Long ship = BODY_TO_SHIP.get(body);
                if (ship != null && ship > 0) out.add(ship);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static long pickDominantFrom(Set<Long> ships) {
        if (ships == null || ships.isEmpty()) return 0;
        long best = 0;
        float bestMag = -1;
        for (Long ship : ships) {
            if (ship == null || ship <= 0) continue;
            ShipForceSnap s = ShipForceLedger.get(ship);
            float mag = s.magSum() + s.forceHits() * 1000f;
            if (mag > bestMag) {
                bestMag = mag;
                best = ship;
            }
        }
        if (best > 0) return best;
        return ships.iterator().next();
    }

    /** 该船是否属于当前窗口最热岛代表 */
    public static boolean isHottestIslandShip(long shipId) {
        return shipId > 0 && (shipId == hottestIslandShipId.get() || HOTTEST_ISLAND_SHIPS.contains(shipId));
    }

    /** 最热岛上全部已映射船（只读视图） */
    public static Set<Long> hottestIslandShipIds() {
        return Collections.unmodifiableSet(HOTTEST_ISLAND_SHIPS);
    }

    public static PhysicsIslandSnap snapshotAndReset() {
        PhysicsIslandSnap s = new PhysicsIslandSnap(
                islandCountMax.getAndSet(0),
                worldPreNs.getAndSet(0),
                islandNsTotal.getAndSet(0),
                islandNsMax.getAndSet(0),
                hottestIslandId.getAndSet(-1),
                hottestIslandShipId.getAndSet(0),
                bodyCountMax.getAndSet(0),
                forceFlushHits.getAndSet(0));
        // 保留 body 映射与最热岛集合跨窗口，避免冷启动丢绑定
        if (BODY_TO_SHIP.size() > 4096) BODY_TO_SHIP.clear();
        return s;
    }

    public static PhysicsIslandSnap peek() {
        return new PhysicsIslandSnap(
                islandCountMax.get(),
                worldPreNs.get(),
                islandNsTotal.get(),
                islandNsMax.get(),
                hottestIslandId.get(),
                hottestIslandShipId.get(),
                bodyCountMax.get(),
                forceFlushHits.get());
    }

    private static void ensureReflect() {
        if (reflectInit) return;
        synchronized (PhysicsIslandTelemetry.class) {
            if (reflectInit) return;
            try {
                Class<?> c = Class.forName(
                        "org.valkyrienskies.physics_api_krunch.KrunchNativePhysicsWorldIsland");
                fIslandId = c.getDeclaredField("islandId");
                fIslandId.setAccessible(true);
                mGetBodies = c.getMethod("getBodies");
            } catch (Throwable ignored) {}
            reflectInit = true;
        }
    }

    private static int listSize(Object list) {
        if (list == null) return 0;
        if (list instanceof java.util.Collection<?> col) return col.size();
        try {
            Method m = list.getClass().getMethod("size");
            Object r = m.invoke(list);
            return r instanceof Number n ? n.intValue() : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static int intListSize(Object list) {
        if (list == null) return 0;
        try {
            if (mBodiesSize == null) mBodiesSize = list.getClass().getMethod("size");
            Object r = mBodiesSize.invoke(list);
            return r instanceof Number n ? n.intValue() : 0;
        } catch (Throwable t) {
            return listSize(list);
        }
    }

    private static int intListGet(Object list, int i) {
        try {
            if (mBodiesGetInt == null) {
                try {
                    mBodiesGetInt = list.getClass().getMethod("getInt", int.class);
                } catch (NoSuchMethodException e) {
                    mBodiesGetInt = list.getClass().getMethod("get", int.class);
                }
            }
            Object r = mBodiesGetInt.invoke(list, i);
            return r instanceof Number n ? n.intValue() : -1;
        } catch (Throwable t) {
            return -1;
        }
    }
}
