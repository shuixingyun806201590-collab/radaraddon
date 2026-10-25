/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.api.operatable;

import com.verr1.controlcraft.foundation.type.JointLevel;

public interface IAdjustableJoint {
    default public void adjust() {
        this.setAdjustment(this.getAdjustment().next());
    }

    public JointLevel getAdjustment();

    public void setAdjustment(JointLevel var1);
}

