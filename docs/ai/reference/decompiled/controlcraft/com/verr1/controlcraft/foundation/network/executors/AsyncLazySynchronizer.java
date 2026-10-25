/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.network.executors;

import com.verr1.controlcraft.content.blocks.NetworkBlockEntity;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.AsyncLazyExecutor;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class AsyncLazySynchronizer {
    private final NetworkBlockEntity delegate;
    private final Map<NetworkKey, BooleanLatch> keys = new ConcurrentHashMap<NetworkKey, BooleanLatch>();
    private final AsyncLazyExecutor executor = new AsyncLazyExecutor(this::doSynchronization);

    public AsyncLazySynchronizer(NetworkBlockEntity delegate) {
        this.delegate = delegate;
        this.executor.setCooldownMillis(45L);
    }

    public void doSynchronization() {
        this.delegate.syncForAllPlayers(true, this.toUpdate());
    }

    private NetworkKey[] toUpdate() {
        ArrayList<NetworkKey> keys = new ArrayList<NetworkKey>();
        for (Map.Entry<NetworkKey, BooleanLatch> entry : this.keys.entrySet()) {
            if (!entry.getValue().poll()) continue;
            keys.add(entry.getKey());
        }
        return (NetworkKey[])keys.toArray(NetworkKey[]::new);
    }

    public void queueUpdate(NetworkKey ... key) {
        for (NetworkKey k : key) {
            this.keys.computeIfAbsent(k, $ -> new BooleanLatch()).set();
        }
        this.executor.executeAsync();
    }

    public void tick() {
        this.executor.execute();
    }

    public void setCooldownMillis(long millis) {
        this.executor.setCooldownMillis(millis);
    }

    private static class BooleanLatch {
        private boolean value = false;

        private BooleanLatch() {
        }

        public boolean poll() {
            boolean val = this.peek();
            this.value = false;
            return val;
        }

        public void set() {
            this.value = true;
        }

        public boolean peek() {
            return this.value;
        }
    }
}

