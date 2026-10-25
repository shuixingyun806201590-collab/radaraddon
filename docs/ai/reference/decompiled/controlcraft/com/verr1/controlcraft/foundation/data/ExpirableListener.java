/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.data;

import java.util.function.Consumer;

public class ExpirableListener<E> {
    private final Consumer<E> consumer;
    private final int MAX_LIVE;
    private int live;

    public ExpirableListener(Consumer<E> consumer, int max_live) {
        this.consumer = consumer;
        this.MAX_LIVE = max_live;
        this.live = max_live;
    }

    public void tick() {
        if (this.live > 0) {
            --this.live;
        }
    }

    public void accept(E e) {
        this.consumer.accept(e);
    }

    public void reset() {
        this.live = this.MAX_LIVE;
    }

    public boolean isExpired() {
        return this.live <= 0;
    }
}

