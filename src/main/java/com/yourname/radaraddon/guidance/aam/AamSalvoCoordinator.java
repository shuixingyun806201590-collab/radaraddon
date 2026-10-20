package com.yourname.radaraddon.guidance.aam;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 同目标多弹错峰：后发弹推迟 pitbull / 末段开机，减少互抢同一预测点。
 */
public final class AamSalvoCoordinator {

    public static final String NBT_SALVO_INDEX = "radaraddon_salvo_idx";
    public static final String NBT_PITBULL_DELAY = "radaraddon_pitbull_delay";

    /** 每发相对前一发推迟的 tick */
    public static final int STAGGER_TICKS = 12;

    private static final Map<String, AtomicInteger> COUNTERS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> SHOTS = new ConcurrentHashMap<>();

    private AamSalvoCoordinator() {}

    private static String key(ServerLevel level, long shipId) {
        return level.dimension().location() + "|" + shipId;
    }

    /** 发射/注册制导时调用：分配齐射序号与 pitbull 延迟。 */
    public static void assign(ServerLevel level, Entity missile, long shipId) {
        if (level == null || missile == null || shipId == 0L) return;
        String k = key(level, shipId);
        int idx = COUNTERS.computeIfAbsent(k, unused -> new AtomicInteger(0)).getAndIncrement();
        missile.getPersistentData().putInt(NBT_SALVO_INDEX, idx);
        missile.getPersistentData().putInt(NBT_PITBULL_DELAY, idx * STAGGER_TICKS);
        SHOTS.put(missile.getUUID(), k);
    }

    public static int pitbullDelayTicks(Entity missile) {
        return missile == null ? 0 : Math.max(0, missile.getPersistentData().getInt(NBT_PITBULL_DELAY));
    }

    public static int salvoIndex(Entity missile) {
        return missile == null ? 0 : Math.max(0, missile.getPersistentData().getInt(NBT_SALVO_INDEX));
    }

    /** 是否已过齐射延迟、允许进入末段/pitbull */
    public static boolean staggerReady(Entity missile, int ageTicks) {
        return ageTicks >= pitbullDelayTicks(missile);
    }

    public static int active(String counterKey) {
        if (counterKey == null) return 0;
        AtomicInteger c = COUNTERS.get(counterKey);
        return c == null ? 0 : Math.max(0, c.get());
    }

    /** Dimension unload; {@link com.yourname.radaraddon.ActiveMissileIndex#clearDimension} supplies {@code location|}. */
    public static void clearDimension(String dimPrefix) {
        if (dimPrefix == null) return;
        COUNTERS.keySet().removeIf(k -> k.startsWith(dimPrefix));
        SHOTS.entrySet().removeIf(e -> e.getValue().startsWith(dimPrefix));
    }

    /** 按 shot 减计数；重复调用幂等。 */
    public static void onMissileDone(UUID id) {
        if (id == null) return;
        String k = SHOTS.remove(id);
        if (k == null) return;
        AtomicInteger c = COUNTERS.get(k);
        if (c == null) return;
        int left = c.decrementAndGet();
        if (left <= 0) COUNTERS.remove(k, c);
    }

    public static void resetForTest() {
        COUNTERS.clear();
        SHOTS.clear();
    }
}
