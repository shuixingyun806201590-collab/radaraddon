/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.content.links.integration;

import net.minecraft.nbt.CompoundTag;

public record IoData(double min, double max, String ioName, boolean enabled, boolean isInput) {
    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("min", this.min);
        tag.m_128347_("max", this.max);
        tag.m_128359_("ioName", this.ioName);
        tag.m_128379_("enabled", this.enabled);
        tag.m_128379_("isInput", this.isInput);
        return tag;
    }

    public static IoData deserialize(CompoundTag tag) {
        return new IoData(tag.m_128459_("min"), tag.m_128459_("max"), tag.m_128461_("ioName"), tag.m_128471_("enabled"), tag.m_128471_("isInput"));
    }
}

