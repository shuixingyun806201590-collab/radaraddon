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

public record ConnectionNbt(String outputName, String outputPortName, String inputName, String inputPortName) {
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("outputName", SerializeUtils.STRING.serialize(this.outputName)).withCompound("outputPortName", SerializeUtils.STRING.serialize(this.outputPortName)).withCompound("inputName", SerializeUtils.STRING.serialize(this.inputName)).withCompound("inputPortName", SerializeUtils.STRING.serialize(this.inputPortName)).build();
    }

    public static ConnectionNbt deserialize(CompoundTag tag) {
        return new ConnectionNbt(SerializeUtils.STRING.deserialize(tag.m_128469_("outputName")), SerializeUtils.STRING.deserialize(tag.m_128469_("outputPortName")), SerializeUtils.STRING.deserialize(tag.m_128469_("inputName")), SerializeUtils.STRING.deserialize(tag.m_128469_("inputPortName")));
    }

    @Override
    @NotNull
    public String toString() {
        return String.format("[(%s.%s) -> (%s.%s)]", this.outputName, this.outputPortName, this.inputName, this.inputPortName);
    }
}

