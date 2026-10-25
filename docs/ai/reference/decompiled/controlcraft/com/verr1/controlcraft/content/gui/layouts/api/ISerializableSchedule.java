/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.control.PID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

public interface ISerializableSchedule {
    public static final NetworkKey SCHEDULE = NetworkKey.create("schedule");

    public PID QPID();

    public PID PPID();

    public void QPID(PID var1);

    public void PPID(PID var1);

    default public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("QPID", (Tag)this.QPID().serialize());
        tag.m_128365_("PPID", (Tag)this.PPID().serialize());
        return tag;
    }

    default public void deserialize(CompoundTag tag) {
        this.QPID(PID.deserialize(tag.m_128469_("QPID")));
        this.PPID(PID.deserialize(tag.m_128469_("PPID")));
    }
}

