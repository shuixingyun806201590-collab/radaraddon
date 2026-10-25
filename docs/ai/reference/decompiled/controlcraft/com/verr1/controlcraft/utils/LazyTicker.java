/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.utils;

public class LazyTicker {
    private int lazyTickCounter = 0;
    private int lazyTickRate = 10;
    private Runnable task = () -> {};

    public LazyTicker(int lazyTickRate, Runnable task) {
        this.lazyTickRate = lazyTickRate;
        this.task = task;
    }

    public void tick() {
        if (this.lazyTickCounter-- > 0) {
            return;
        }
        this.lazyTickCounter = this.lazyTickRate;
        this.task.run();
    }
}

