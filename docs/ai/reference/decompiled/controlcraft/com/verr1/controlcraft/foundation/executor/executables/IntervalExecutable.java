/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.executor.executables;

import com.verr1.controlcraft.foundation.api.operatable.Executable;

public class IntervalExecutable
implements Executable {
    private final int intervalTicks;
    private int counter = 0;
    private final Runnable runnable;
    private Runnable onExpired;

    public IntervalExecutable(Runnable runnable, int intervalTicks, int totalCycles) {
        this.onExpired = () -> {};
        this.runnable = runnable;
        this.counter = intervalTicks * totalCycles;
        this.intervalTicks = intervalTicks;
    }

    public IntervalExecutable(Runnable runnable, Runnable onExpired, int intervalTicks, int totalCycles) {
        this.onExpired = () -> {};
        this.runnable = runnable;
        this.counter = intervalTicks * totalCycles;
        this.intervalTicks = intervalTicks;
        this.onExpired = onExpired;
    }

    @Override
    public void run() {
        this.runnable.run();
    }

    @Override
    public void onRemove() {
        this.onExpired.run();
    }

    @Override
    public boolean shouldRun() {
        return this.counter % this.intervalTicks == 0;
    }

    @Override
    public boolean shouldRemove() {
        return this.counter <= 0;
    }

    @Override
    public void tick() {
        if (this.counter > 0) {
            --this.counter;
        }
    }
}

