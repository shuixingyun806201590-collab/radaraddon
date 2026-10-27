package com.yourname.radaraddon.guidance.aam;

import java.util.concurrent.ConcurrentHashMap;

/** 目标离开缓存再回来时换代。代次不是同一拍的 updateTick。 */
public final class IrLockEpoch {
    private static final ConcurrentHashMap<Long, Long> EPOCH = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Boolean> HERE = new ConcurrentHashMap<>();

    private IrLockEpoch() {}

    public static long observe(long shipId, boolean present) {
        if (shipId == 0L) return 0L;
        if (!present) {
            HERE.put(shipId, Boolean.FALSE);
            return EPOCH.getOrDefault(shipId, 0L);
        }
        Boolean was = HERE.put(shipId, Boolean.TRUE);
        if (was == null || !was) return EPOCH.merge(shipId, 1L, Long::sum);
        return EPOCH.getOrDefault(shipId, 1L);
    }

    public static void clear() {
        EPOCH.clear();
        HERE.clear();
    }
}
