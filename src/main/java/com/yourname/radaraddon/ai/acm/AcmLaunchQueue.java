package com.yourname.radaraddon.ai.acm;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Decide first, launch after all aircraft have sampled this tick. Pure, server-thread confined. */
public final class AcmLaunchQueue {
    private final Map<Object, Map<Object, AcmLaunchRequest>> levels = new IdentityHashMap<>();

    public void offer(Object level, Object pilot, long tick, Runnable commit) {
        Map<Object, AcmLaunchRequest> pending = levels.computeIfAbsent(level, k -> new LinkedHashMap<>());
        AcmLaunchRequest old = pending.get(pilot);
        if (old == null || old.tick != tick) pending.put(pilot, new AcmLaunchRequest(tick, commit));
    }

    public void cancel(Object level, Object pilot) {
        Map<Object, AcmLaunchRequest> pending = levels.get(level);
        if (pending != null) pending.remove(pilot);
    }

    public void flush(Object level, long tick) {
        Map<Object, AcmLaunchRequest> pending = levels.get(level);
        if (pending == null) return;
        // Remove before invoking a callback. Release/cancellation may invalidate another pending pilot.
        for (Object pilot : new ArrayList<>(pending.keySet())) {
            AcmLaunchRequest request = pending.remove(pilot);
            if (request != null && request.tick == tick) request.commit.run();
        }
        if (pending.isEmpty()) levels.remove(level);
    }

    public void unload(Object level) {
        Map<Object, AcmLaunchRequest> pending = levels.remove(level);
        if (pending != null) pending.clear();
    }
    public void clear() {
        for (Map<Object, AcmLaunchRequest> pending : levels.values()) pending.clear();
        levels.clear();
    }
}
