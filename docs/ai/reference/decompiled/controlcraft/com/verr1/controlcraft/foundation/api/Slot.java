/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.api;

public interface Slot<T> {
    public static <Q> Slot<Q> createEmpty(Class<Q> clazz) {
        return new Slot<Q>(){

            @Override
            public Q get() {
                return null;
            }

            @Override
            public void set(Q t) {
            }
        };
    }

    public T get();

    public void set(T var1);
}

