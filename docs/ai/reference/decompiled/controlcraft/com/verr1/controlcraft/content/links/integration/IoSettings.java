/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.content.links.integration;

import net.minecraft.nbt.CompoundTag;

public record IoSettings(double min, double max, boolean enabled) {
    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("min", this.min);
        tag.m_128347_("max", this.max);
        tag.m_128379_("enabled", this.enabled);
        return tag;
    }

    public static IoSettings deserialize(CompoundTag tag) {
        return new IoSettings(tag.m_128459_("min"), tag.m_128459_("max"), tag.m_128471_("enabled"));
    }
}

