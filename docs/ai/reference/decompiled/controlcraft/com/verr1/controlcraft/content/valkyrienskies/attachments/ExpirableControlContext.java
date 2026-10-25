/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import java.util.function.Supplier;

public class ExpirableControlContext<T> {
    private final Supplier<T> contextProvider;
    private int live;
    private final int MAX_LIVE = 10;

    public ExpirableControlContext(Supplier<T> contextProvider) {
        this.contextProvider = contextProvider;
        this.live = 10;
    }

    public boolean expired() {
        return this.live <= 0;
    }

    public T context() {
        return this.contextProvider.get();
    }

    public void tick() {
        if (this.live > 0) {
            --this.live;
        }
    }
}

