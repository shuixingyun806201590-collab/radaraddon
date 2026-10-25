/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.data.links;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;

public record StringBoolean(String name, boolean enabled) {
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("name", SerializeUtils.STRING.serialize(this.name)).withCompound("enabled", SerializeUtils.BOOLEAN.serialize(this.enabled)).build();
    }

    public static StringBoolean deserialize(CompoundTag tag) {
        return new StringBoolean(SerializeUtils.STRING.deserialize(tag.m_128469_("name")), SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("enabled")));
    }
}

