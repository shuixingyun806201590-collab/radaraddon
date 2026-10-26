package com.yourname.radaraddon.ecs2;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Hit receipts written where a weapon actually destroys a threat (interceptor fuse on the real target,
 * CIWS kill). A threat that only disappears has no receipt and stays "lost, unconfirmed".
 * Runtime only, bounded, keyed by dimension + threat UUID.
 */
public final class EcsHitReceipts {
    public static final int CAP = 512;
    /** Receipts older than this are dropped (game ticks). */
    public static final long KEEP_TICKS = 20L * 60;

    private static final Map<String, EcsHitReceipt> BY_KEY = new LinkedHashMap<>();

    private EcsHitReceipts() {}

    private static String key(String dimension, UUID threat) {
        return (dimension == null ? "" : dimension) + "|" + threat;
    }

    public static synchronized void record(String dimension, UUID threat, EcsShooterKind kind, int interceptorId, long tick) {
        if (threat == null || kind == null) return;
        BY_KEY.remove(key(dimension, threat));
        BY_KEY.put(key(dimension, threat), new EcsHitReceipt(kind, interceptorId, tick));
        while (BY_KEY.size() > CAP) {
            Iterator<String> it = BY_KEY.keySet().iterator();
            it.next();
            it.remove();
        }
    }

    public static synchronized EcsHitReceipt get(String dimension, UUID threat, long now) {
        if (threat == null) return null;
        EcsHitReceipt r = BY_KEY.get(key(dimension, threat));
        if (r == null) return null;
        if (now - r.tick() > KEEP_TICKS || now < r.tick()) {
            BY_KEY.remove(key(dimension, threat));
            return null;
        }
        return r;
    }

    public static synchronized void clearDimension(String dimension) {
        String prefix = (dimension == null ? "" : dimension) + "|";
        BY_KEY.keySet().removeIf(k -> k.startsWith(prefix));
    }

    public static synchronized void clearAll() {
        BY_KEY.clear();
    }
}
