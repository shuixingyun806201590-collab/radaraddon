package com.yourname.radaraddon.cannon;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

class ShipFireStats {
    private final Map<CannonType, ArrayDeque<Long>> fireTicks = new EnumMap<>(CannonType.class);
    private final Set<CannonType> triggered = EnumSet.noneOf(CannonType.class);

    void addFire(CannonType type, long tick, int window) {
        ArrayDeque<Long> deque = fireTicks.computeIfAbsent(type, k -> new ArrayDeque<>());
        while (!deque.isEmpty() && tick - deque.peekFirst() > window) {
            deque.pollFirst();
        }
        if (deque.isEmpty()) triggered.remove(type);
        deque.addLast(tick);
    }

    int getCount(CannonType type) {
        return fireTicks.getOrDefault(type, new ArrayDeque<>()).size();
    }

    boolean hasTriggered(CannonType type) {
        return triggered.contains(type);
    }

    void markTriggered(CannonType type) {
        triggered.add(type);
    }

    boolean isExpired(long now, int window) {
        var it = fireTicks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<CannonType, ArrayDeque<Long>> entry = it.next();
            ArrayDeque<Long> deque = entry.getValue();
            while (!deque.isEmpty() && now - deque.peekFirst() > window) {
                deque.pollFirst();
            }
            if (deque.isEmpty()) {
                triggered.remove(entry.getKey());
                it.remove();
            }
        }
        return fireTicks.isEmpty();
    }
}
