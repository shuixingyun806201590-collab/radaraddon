package com.yourname.radaraddon.sensor;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/** Update ≠ query. Game tick publishes snapshots; kernel only reads the latest. */
public final class SensorWorldBank {
    private final ConcurrentHashMap<Long, SensorSnapshot> byDim = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<SensorSnapshot> incoming = new ConcurrentLinkedQueue<>();
    private final AtomicLong terrainVer = new AtomicLong();
    private final AtomicLong dynamicVer = new AtomicLong();
    private final AtomicLong radarVer = new AtomicLong();

    public void offer(SensorSnapshot snap) {
        if (snap != null) incoming.offer(snap);
    }

    public int drain() {
        SensorSnapshot s;
        int n = 0;
        while (n < 32 && (s = incoming.poll()) != null) {
            byDim.put(s.dimKey, s);
            n++;
        }
        return n;
    }

    public SensorSnapshot snapshot(long dimKey) {
        drain();
        SensorSnapshot s = byDim.get(dimKey);
        return s != null ? s : SensorSnapshot.empty(dimKey);
    }

    public long nextTerrain() {
        return terrainVer.incrementAndGet();
    }

    public long nextDynamic() {
        return dynamicVer.incrementAndGet();
    }

    public long nextRadar() {
        return radarVer.incrementAndGet();
    }

    public void clear(long dimKey) {
        byDim.remove(dimKey);
    }
}
