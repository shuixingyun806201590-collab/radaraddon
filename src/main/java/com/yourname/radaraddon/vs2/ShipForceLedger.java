package com.yourname.radaraddon.vs2;

import com.google.common.collect.MapMaker;
import javax.annotation.Nullable;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 每船施力账本（控制学 PhysShipWrapper + 本模组 GameTickForceApplier）。
 * 统计窗口与 {@link PhysicsTelemetry#tick} 对齐：采样后 {@link #snapshotAndReset()}。
 */
public final class ShipForceLedger {

    private static final Map<Long, ShipForceAcc> ACC = new ConcurrentHashMap<>();
    /**
     * GameTickForceApplier -> shipId / ship 实例（冲量兜底用）。Weak, identity-keyed (Guava weakKeys compares with ==):
     * a deleted ship and its applier drop out by themselves. The old identityHashCode keys never left (a strong ref to
     * every ship that ever had forces) and could collide onto another ship's id / mass (review 10-21).
     */
    private static final Map<Object, Long> APPLIER_SHIP = new MapMaker().weakKeys().makeMap();
    private static final Map<Object, Object> APPLIER_SHIP_OBJ = new MapMaker().weakKeys().weakValues().makeMap();
    private static final Set<Long> HOT_INDUCERS = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Long> SAMPLE_START_NS = new ThreadLocal<>();

    private ShipForceLedger() {}

    public static boolean isHotInducer(long shipId) {
        return shipId > 0 && HOT_INDUCERS.contains(shipId);
    }

    /** 负载 OK 时清空热诱导；过载时保留最近 snapshot 窗口结果 */
    public static void refreshHotInducers(boolean overload) {
        if (!overload) HOT_INDUCERS.clear();
    }

    public static void bindApplier(Object applier, long shipId) {
        if (applier == null || shipId <= 0) return;
        APPLIER_SHIP.put(applier, shipId);
    }

    public static void bindApplier(Object applier, Object ship) {
        if (applier == null || ship == null) return;
        long shipId = VS2ReflectionHelper.getShipId(ship);
        if (shipId > 0) APPLIER_SHIP.put(applier, shipId);
        APPLIER_SHIP_OBJ.put(applier, ship);
    }

    public static void queuedControl(Object applier) {
        if (IdleShipGate.tracking() || IslandScheduler.active()) {
            long id = shipIdOfApplier(applier);
            if (id > 0) ShipQosManager.ensureAwakeForControl(id);
        }
    }

    public static long shipIdOfApplier(Object applier) {
        if (applier == null) return 0L;
        Long id = APPLIER_SHIP.get(applier);
        return id == null ? 0L : id;
    }

    @Nullable
    public static Object shipOfApplier(Object applier) {
        if (applier == null) return null;
        return APPLIER_SHIP_OBJ.get(applier);
    }

    private static final Map<Class<?>, java.lang.reflect.Method> MASS_GETTER = new ConcurrentHashMap<>();

    /** 物理线程每次施力都问质量：getMethod 按类缓存一次；取不到返回 0（与原行为一致）。 */
    public static double massOf(@Nullable Object ship) {
        if (ship == null) return 0.0;
        try {
            java.lang.reflect.Method m = MASS_GETTER.get(ship.getClass());
            if (m == null) {
                m = ship.getClass().getMethod("getMass");
                MASS_GETTER.put(ship.getClass(), m);
            }
            return m.invoke(ship) instanceof Number n ? n.doubleValue() : 0.0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0.0;
        }
    }

    public static void beginJavaSample() {
        SAMPLE_START_NS.set(System.nanoTime());
    }

    public static void endJavaSampleForce(long shipId, double mag) {
        long start = SAMPLE_START_NS.get() == null ? 0L : SAMPLE_START_NS.get();
        SAMPLE_START_NS.remove();
        long dt = start <= 0 ? 0 : Math.max(0, System.nanoTime() - start);
        record(shipId, true, mag, dt);
    }

    public static void endJavaSampleTorque(long shipId, double mag) {
        long start = SAMPLE_START_NS.get() == null ? 0L : SAMPLE_START_NS.get();
        SAMPLE_START_NS.remove();
        long dt = start <= 0 ? 0 : Math.max(0, System.nanoTime() - start);
        record(shipId, false, mag, dt);
    }

    /** 无计时，仅计数（回退） */
    public static void recordForce(long shipId, double mag) {
        record(shipId, true, mag, 0);
    }

    public static void recordTorque(long shipId, double mag) {
        record(shipId, false, mag, 0);
    }

    public static void recordViaApplier(Object applier, boolean force, double mag, long javaNs) {
        if (applier == null) return;
        Long id = APPLIER_SHIP.get(applier);
        if (id == null || id <= 0) return;
        record(id, force, mag, javaNs);
    }

    private static void record(long shipId, boolean force, double mag, long javaNs) {
        if (shipId <= 0) return;
        if (!Double.isFinite(mag) || ShipQosManager.isForceMagnitudeInvalid(mag)) {
            // 非法力：不计入账本峰值，避免误标；由调用方丢弃施力
            return;
        }
        ShipForceAcc a = ACC.computeIfAbsent(shipId, k -> new ShipForceAcc());
        if (force) a.forceHits.incrementAndGet();
        else a.torqueHits.incrementAndGet();
        addMag(a, Math.abs(mag));
        if (javaNs > 0) a.javaNs.addAndGet(javaNs);
    }

    private static void addMag(ShipForceAcc a, double mag) {
        long prev;
        double sum;
        do {
            prev = a.magSumBits.get();
            sum = Double.longBitsToDouble(prev) + mag;
        } while (!a.magSumBits.compareAndSet(prev, Double.doubleToRawLongBits(sum)));
    }

    public static ShipForceSnap get(long shipId) {
        ShipForceAcc a = ACC.get(shipId);
        if (a == null) return ShipForceSnap.ZERO;
        return new ShipForceSnap(a.forceHits.get(), a.torqueHits.get(),
                (float) Double.longBitsToDouble(a.magSumBits.get()), a.javaNs.get());
    }

    /** Force + torque calls per ship since the last reset, without resetting (light PhysTPS sampler, PhysLowTpsSuspects). */
    public static Map<Long, Integer> totals() {
        Map<Long, Integer> out = new java.util.HashMap<>(ACC.size() * 2);
        for (Map.Entry<Long, ShipForceAcc> e : ACC.entrySet()) {
            out.put(e.getKey(), e.getValue().forceHits.get() + e.getValue().torqueHits.get());
        }
        return out;
    }

    /** 取出窗口快照并清零计数（保留 applier 绑定）；同步刷新热诱导集合 */
    static void endSession() {
        sampled=Map.of(); sampledTick=Integer.MIN_VALUE;
        HOT_INDUCERS.clear(); ACC.clear(); APPLIER_SHIP.clear(); APPLIER_SHIP_OBJ.clear();
    }
    private static int sampledTick=Integer.MIN_VALUE;
    private static Map<Long,ShipForceSnap> sampled=Map.of();
    static Map<Long,ShipForceSnap> snapshotForTick(int tick) {
        if (sampledTick!=tick) { sampled=snapshotAndReset(); sampledTick=tick; }
        return sampled;
    }
    public static Map<Long, ShipForceSnap> snapshotAndReset() {
        Map<Long, ShipForceSnap> out = new ConcurrentHashMap<>();
        Set<Long> hot = ConcurrentHashMap.newKeySet();
        for (Map.Entry<Long, ShipForceAcc> e : ACC.entrySet()) {
            ShipForceAcc a = e.getValue();
            ShipForceSnap s = new ShipForceSnap(
                    a.forceHits.getAndSet(0),
                    a.torqueHits.getAndSet(0),
                    (float) Double.longBitsToDouble(a.magSumBits.getAndSet(Double.doubleToRawLongBits(0))),
                    a.javaNs.getAndSet(0));
            out.put(e.getKey(), s);
            if (s.inducerHot()) hot.add(e.getKey());
        }
        HOT_INDUCERS.clear();
        HOT_INDUCERS.addAll(hot);
        return out;
    }
}
