package com.yourname.radaraddon.cannon;

import java.util.concurrent.ConcurrentLinkedQueue;

/** Only the server dereferences owner. Invalidating the cell severs the link even during a slow sample. */
final class CannonHeightJob implements Runnable {
    volatile CannonFarSurface owner;
    final long key;
    private final CannonFarSurface.Heights source;
    private final ConcurrentLinkedQueue<CannonHeightJob> done;
    private static final java.util.concurrent.atomic.AtomicBoolean WARNED = new java.util.concurrent.atomic.AtomicBoolean();
    int top = CannonFarSurface.UNKNOWN;

    CannonHeightJob(CannonFarSurface owner, long key, CannonFarSurface.Heights source,
                    ConcurrentLinkedQueue<CannonHeightJob> done) {
        this.owner = owner;
        this.key = key;
        this.source = source;
        this.done = done;
    }

    @Override public void run() {
        try {
            if (owner != null) top = source.column((int)(key >> 32) * 4 + 2, (int)key * 4 + 2);
        } catch (RuntimeException failure) {
            if (WARNED.compareAndSet(false, true))
                com.mojang.logging.LogUtils.getLogger().warn("远距地表采样失败，将保留待查区间并重试", failure);
        } finally {
            done.add(this);
        }
    }
}
