/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.data;

public class SynchronizedField<T> {
    volatile T data;
    final Object lock = new Object();

    public SynchronizedField(T data) {
        this.data = data;
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void write(T data) {
        Object object = this.lock;
        synchronized (object) {
            this.data = data;
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public T read() {
        Object object = this.lock;
        synchronized (object) {
            return this.data;
        }
    }
}

