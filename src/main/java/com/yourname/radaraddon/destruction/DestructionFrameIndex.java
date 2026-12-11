package com.yourname.radaraddon.destruction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A short-lived, identity-preserving view of one blast's commit cells.
 * Nested dimension / ship maps avoid creating a key or scanning every cell
 * again for each Forge ExplosionEvent.Detonate and ship integrity callback.
 * Append order is exactly the original commit table's encounter order.
 */
final class DestructionFrameIndex<T> {
    private final Map<String, Map<Long, List<T>>> byDimension = new HashMap<>();

    void add(String dimension, long shipId, T cell) {
        byDimension.computeIfAbsent(dimension, unused -> new HashMap<>())
                .computeIfAbsent(shipId, unused -> new ArrayList<>()).add(cell);
    }

    List<T> at(String dimension, long shipId) {
        Map<Long, List<T>> frames = byDimension.get(dimension);
        return frames == null ? List.of() : frames.getOrDefault(shipId, List.of());
    }
}
