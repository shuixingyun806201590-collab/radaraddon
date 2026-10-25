/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.foundation.cimulink.game.circuit;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public record Summary(String registerName, CompoundTag componentTag) {
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("registeredName", SerializeUtils.STRING.serialize(this.registerName)).withCompound("componentTag", this.componentTag).build();
    }

    public static Summary deserialize(CompoundTag tag) {
        return new Summary(SerializeUtils.STRING.deserialize(tag.m_128469_("registeredName")), tag.m_128469_("componentTag"));
    }

    @Override
    @NotNull
    public String toString() {
        return String.format("[type: %s |saved: {%s}]", this.registerName, this.componentTag);
    }
}

