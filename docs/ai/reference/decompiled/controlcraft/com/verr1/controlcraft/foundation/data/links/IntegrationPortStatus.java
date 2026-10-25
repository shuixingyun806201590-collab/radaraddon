/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.links;

import net.minecraft.nbt.CompoundTag;

public record IntegrationPortStatus(String portName, double value, boolean isInput, boolean enabled) {
    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128359_("portName", this.portName);
        tag.m_128347_("value", this.value);
        tag.m_128379_("isInput", this.isInput);
        tag.m_128379_("enabled", this.enabled);
        return tag;
    }

    public static IntegrationPortStatus deserialize(CompoundTag tag) {
        return new IntegrationPortStatus(tag.m_128461_("portName"), tag.m_128459_("value"), tag.m_128471_("isInput"), tag.m_128471_("enabled"));
    }
}

