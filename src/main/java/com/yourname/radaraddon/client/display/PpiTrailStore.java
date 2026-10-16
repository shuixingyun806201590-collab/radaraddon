package com.yourname.radaraddon.client.display;

import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-source PPI trail history for blips (normalized 0–1 coordinates).
 */
public final class PpiTrailStore {

    public static final class Point {
        public final float nx;
        public final float ny;
        public final long timeMs;

        public Point(float nx, float ny, long timeMs) {
            this.nx = nx;
            this.ny = ny;
            this.timeMs = timeMs;
        }
    }

    private static final long TRAIL_MS = 2500L;
    private static final int MAX_POINTS = 16;

    private static final Map<BlockPos, Map<Long, Deque<Point>>> BY_SOURCE = new ConcurrentHashMap<>();

    private PpiTrailStore() {}

    public static void push(BlockPos source, long shipId, float nx, float ny) {
        if (source == null) return;
        BlockPos key = source.immutable();
        long now = System.currentTimeMillis();
        Map<Long, Deque<Point>> perId = BY_SOURCE.computeIfAbsent(key, k -> new ConcurrentHashMap<>());
        Deque<Point> trail = perId.computeIfAbsent(shipId, id -> new ArrayDeque<>());
        trail.addLast(new Point(nx, ny, now));
        while (trail.size() > MAX_POINTS) trail.removeFirst();
        pruneTrail(trail, now);
    }

    public static List<Point> getTrail(BlockPos source, long shipId) {
        if (source == null) return List.of();
        Map<Long, Deque<Point>> perId = BY_SOURCE.get(source.immutable());
        if (perId == null) return List.of();
        Deque<Point> trail = perId.get(shipId);
        if (trail == null || trail.isEmpty()) return List.of();
        long now = System.currentTimeMillis();
        pruneTrail(trail, now);
        return new ArrayList<>(trail);
    }

    public static void prune(BlockPos source) {
        if (source == null) return;
        Map<Long, Deque<Point>> perId = BY_SOURCE.get(source.immutable());
        if (perId == null) return;
        long now = System.currentTimeMillis();
        perId.values().forEach(d -> pruneTrail(d, now));
        perId.entrySet().removeIf(e -> e.getValue().isEmpty());
    }

    /** 断线/退档：BlockPos 键在新存档无意义，全部丢弃。 */
    public static void clearAll() {
        BY_SOURCE.clear();
    }

    private static void pruneTrail(Deque<Point> trail, long now) {
        while (!trail.isEmpty() && now - trail.peekFirst().timeMs > TRAIL_MS) {
            trail.removeFirst();
        }
    }
}
