/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.links;

import net.minecraft.nbt.CompoundTag;

public record StringBooleanDouble(String name, boolean enabled, double value) {
    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128359_("name", this.name);
        tag.m_128379_("enabled", this.enabled);
        tag.m_128347_("value", this.value);
        return tag;
    }

    public static StringBooleanDouble deserialize(CompoundTag tag) {
        return new StringBooleanDouble(tag.m_128461_("name"), tag.m_128471_("enabled"), tag.m_128459_("value"));
    }
}

