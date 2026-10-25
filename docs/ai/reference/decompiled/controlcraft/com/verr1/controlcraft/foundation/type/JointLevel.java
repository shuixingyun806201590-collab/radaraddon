/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.util.StringRepresentable
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.type;

import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;

public enum JointLevel implements StringRepresentable
{
    BASE(0.25),
    HALF(0.5),
    THREE_QUARTER(0.75),
    FULL(1.0);

    private final double height;

    private JointLevel(double height) {
        this.height = height;
    }

    public JointLevel next() {
        return JointLevel.values()[(this.ordinal() + 1) % JointLevel.values().length];
    }

    public JointLevel previous() {
        return JointLevel.values()[(this.ordinal() + JointLevel.values().length - 1) % JointLevel.values().length];
    }

    public double length() {
        return this.height;
    }

    @NotNull
    public String m_7912_() {
        return this.name().toLowerCase();
    }
}

