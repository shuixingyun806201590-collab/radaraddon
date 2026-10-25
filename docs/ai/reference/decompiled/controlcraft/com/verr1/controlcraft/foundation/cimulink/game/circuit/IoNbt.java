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

public record IoNbt(boolean isInput, String ioName, String componentName, String portName) {
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("isInput", SerializeUtils.BOOLEAN.serialize(this.isInput)).withCompound("ioName", SerializeUtils.STRING.serialize(this.ioName)).withCompound("componentName", SerializeUtils.STRING.serialize(this.componentName)).withCompound("portName", SerializeUtils.STRING.serialize(this.portName)).build();
    }

    public static IoNbt deserialize(CompoundTag tag) {
        return new IoNbt(SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isInput")), SerializeUtils.STRING.deserialize(tag.m_128469_("ioName")), SerializeUtils.STRING.deserialize(tag.m_128469_("componentName")), SerializeUtils.STRING.deserialize(tag.m_128469_("portName")));
    }

    @Override
    @NotNull
    public String toString() {
        String in_out = this.isInput ? "IN" : "OUT";
        return String.format("[(Global %s.%s) -> (%s.%s)]", in_out, this.ioName, this.componentName, this.portName);
    }
}

