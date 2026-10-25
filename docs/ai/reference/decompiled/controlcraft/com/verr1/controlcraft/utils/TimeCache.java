/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.utils;

public class TimeCache {
    private static long cachedTime = System.currentTimeMillis();

    public static void tick() {
        cachedTime = System.currentTimeMillis();
    }

    public static long time() {
        return cachedTime;
    }
}

