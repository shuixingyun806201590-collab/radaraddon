/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.executor.executables;

import com.verr1.controlcraft.foundation.api.operatable.Executable;
import java.util.function.Supplier;

public class ConditionExecutable
implements Executable {
    private Supplier<Boolean> condition = () -> false;
    private int expirationTicks;
    private final Runnable task;
    private Runnable orElse = () -> {};
    private boolean latest = false;
    private boolean alreadyRun = false;

    public ConditionExecutable(Runnable orElse, Runnable task, int expirationTicks, Supplier<Boolean> condition) {
        this.orElse = orElse;
        this.task = task;
        this.expirationTicks = expirationTicks;
        this.condition = condition;
    }

    @Override
    public boolean shouldRun() {
        return this.latest;
    }

    @Override
    public boolean shouldRemove() {
        return this.expirationTicks < 0;
    }

    @Override
    public void tick() {
        this.latest = !this.alreadyRun && this.condition.get() != false;
        --this.expirationTicks;
    }

    @Override
    public void run() {
        if (this.alreadyRun) {
            return;
        }
        this.alreadyRun = true;
        this.expirationTicks = -1;
        this.task.run();
    }

    @Override
    public void onRemove() {
        if (this.alreadyRun) {
            return;
        }
        this.orElse.run();
    }

    public static class builder {
        private Supplier<Boolean> condition = () -> false;
        private int expirationTicks = 10;
        private final Runnable task;
        private Runnable orElse = () -> {};

        public builder(Runnable task) {
            this.task = task;
        }

        public builder withCondition(Supplier<Boolean> condition) {
            this.condition = condition;
            return this;
        }

        public builder withExpirationTicks(int expirationTicks) {
            this.expirationTicks = expirationTicks;
            return this;
        }

        public builder withOrElse(Runnable orElse) {
            this.orElse = orElse;
            return this;
        }

        public ConditionExecutable build() {
            return new ConditionExecutable(this.orElse, this.task, this.expirationTicks, this.condition);
        }
    }
}

