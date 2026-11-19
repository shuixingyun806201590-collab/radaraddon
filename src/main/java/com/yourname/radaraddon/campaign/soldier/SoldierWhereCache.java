package com.yourname.radaraddon.campaign.soldier;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * SOLDIER-FIX1: one conversion per player per tick (playerPos looks a ship up each time; 24 soldiers ask every tick). A failed
 * conversion (null) is cached too. Overworld siege code only (the key has no dimension); server thread only. Pure Java, top-level.
 */
public final class SoldierWhereCache {
    private final Map<UUID, double[]> map = new HashMap<>();
    private long tick = Long.MIN_VALUE;
    private int computed;

    public double[] get(long now, UUID id, Supplier<double[]> compute) {
        if (now != tick) { map.clear(); tick = now; }
        if (map.containsKey(id)) return map.get(id);
        double[] v = compute.get();
        computed++;
        map.put(id, v);
        return v;
    }

    /** Conversions done so far (tests). */
    public int computed() {
        return computed;
    }

    public void clear() {
        map.clear();
        tick = Long.MIN_VALUE;
    }
}
