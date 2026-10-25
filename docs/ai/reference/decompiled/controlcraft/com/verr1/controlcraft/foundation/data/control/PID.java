/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.control;

import net.minecraft.nbt.CompoundTag;

public record PID(double p, double i, double d) {
    public static PID EMPTY = new PID(0.0, 0.0, 0.0);

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("P", this.p);
        tag.m_128347_("I", this.i);
        tag.m_128347_("D", this.d);
        return tag;
    }

    public static PID deserialize(CompoundTag tag) {
        return new PID(tag.m_128459_("P"), tag.m_128459_("I"), tag.m_128459_("D"));
    }
}
