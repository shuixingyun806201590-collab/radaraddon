/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.api.operatable;

public interface Executable
extends Runnable {
    public boolean shouldRun();

    public boolean shouldRemove();

    default public void onRemove() {
    }

    public void tick();
}

