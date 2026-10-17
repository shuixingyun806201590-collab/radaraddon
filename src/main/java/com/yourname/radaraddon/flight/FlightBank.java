package com.yourname.radaraddon.flight;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** 中段样本进队列，工作线程只保留每枚弹最新一帧结果。 */
public final class FlightBank {

    private final ConcurrentLinkedQueue<FlightSample> incoming = new ConcurrentLinkedQueue<>();
    private final ConcurrentHashMap<Long, FlightWrite> ready = new ConcurrentHashMap<>();

    public void offer(FlightSample sample) {
        if (sample != null) incoming.offer(sample);
    }

    public int drain() {
        FlightSample s;
        int n = 0;
        while (n < 64 && (s = incoming.poll()) != null) {
            ready.put(s.uuidMost ^ s.uuidLeast, FlightKernel.integrate(s, 1));
            n++;
            if (ready.size() > 512) {
                long cutoff = s.gameTime - 2L;
                ready.entrySet().removeIf(e -> e.getValue() == null || e.getValue().gameTime < cutoff);
            }
        }
        return n;
    }

    public FlightWrite takeFresh(long uuidMost, long uuidLeast, long gameTime) {
        FlightWrite w = ready.get(uuidMost ^ uuidLeast);
        if (w == null) return null;
        if (w.uuidMost != uuidMost || w.uuidLeast != uuidLeast) return null;
        if (w.gameTime != gameTime - 1) return null;
        ready.remove(uuidMost ^ uuidLeast);
        return w;
    }

    public boolean hasFresh(long uuidMost, long uuidLeast, long gameTime) {
        FlightWrite w = ready.get(uuidMost ^ uuidLeast);
        return w != null && w.uuidMost == uuidMost && w.uuidLeast == uuidLeast && w.gameTime == gameTime - 1;
    }
}
