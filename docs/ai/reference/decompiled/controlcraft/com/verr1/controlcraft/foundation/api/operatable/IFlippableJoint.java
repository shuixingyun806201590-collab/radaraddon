/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.api.operatable;

public interface IFlippableJoint {
    default public void flip() {
        this.setFlipped(!this.isFlipped());
    }

    public boolean isFlipped();

    public void setFlipped(boolean var1);
}

