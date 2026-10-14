package com.yourname.radaraddon.guidance.aam;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** 齐射序号。不引用 Minecraft，桩测直接调用。 */
public final class AamSalvoBook {
    private static final Map<String, AtomicInteger> COUNTERS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> SHOTS = new ConcurrentHashMap<>();

    private AamSalvoBook() {}

    public static int note(String key, UUID id) {
        if (key == null || id == null) return 0;
        int idx = COUNTERS.computeIfAbsent(key, unused -> new AtomicInteger(0)).getAndIncrement();
        SHOTS.put(id, key);
        return idx;
    }

    public static int active(String key) {
        if (key == null) return 0;
        AtomicInteger count = COUNTERS.get(key);
        return count == null ? 0 : Math.max(0, count.get());
    }

    public static void done(UUID id) {
        if (id == null) return;
        String key = SHOTS.remove(id);
        if (key == null) return;
        AtomicInteger count = COUNTERS.get(key);
        if (count == null) return;
        if (count.decrementAndGet() <= 0) COUNTERS.remove(key, count);
    }

    public static void clearPrefix(String prefix) {
        if (prefix == null) return;
        COUNTERS.keySet().removeIf(key -> key.startsWith(prefix));
        SHOTS.entrySet().removeIf(entry -> entry.getValue().startsWith(prefix));
    }

    public static void reset() {
        COUNTERS.clear();
        SHOTS.clear();
    }
}
