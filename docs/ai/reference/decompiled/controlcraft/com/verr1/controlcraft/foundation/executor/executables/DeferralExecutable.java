/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.executor.executables;

import com.verr1.controlcraft.foundation.api.operatable.Executable;
import org.jetbrains.annotations.NotNull;

public class DeferralExecutable
implements Executable {
    private int counter = 0;
    private Runnable task = () -> {};

    public DeferralExecutable(@NotNull Runnable task, int deferralTicks) {
        this.counter = deferralTicks;
        this.task = task;
    }

    @Override
    public boolean shouldRun() {
        return this.counter == 0;
    }

    @Override
    public boolean shouldRemove() {
        return this.counter <= 0;
    }

    @Override
    public void tick() {
        if (this.counter >= 0) {
            --this.counter;
        }
    }

    @Override
    public void run() {
        this.task.run();
    }
}

