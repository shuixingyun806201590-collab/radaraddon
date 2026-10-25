/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.network.executors;

import com.verr1.controlcraft.utils.TimeCache;

public class AsyncLazyExecutor {
    private final Runnable task;
    private boolean shouldRun = false;
    private long cooldownMillis;
    private long lastExecutionTime = 0L;

    public AsyncLazyExecutor(Runnable task) {
        this.task = task;
        this.cooldownMillis = 10L;
    }

    public void setCooldownMillis(long cooldownMillis) {
        this.cooldownMillis = cooldownMillis;
    }

    public void executeAsync() {
        long currentTime = TimeCache.time();
        if (currentTime - this.lastExecutionTime >= this.cooldownMillis) {
            this.shouldRun = true;
            this.lastExecutionTime = currentTime;
        }
    }

    public void execute() {
        if (this.shouldRun) {
            this.task.run();
            this.shouldRun = false;
        }
    }
}

