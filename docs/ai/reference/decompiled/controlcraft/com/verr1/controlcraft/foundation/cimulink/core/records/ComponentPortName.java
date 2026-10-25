/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.core.records;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public record ComponentPortName(String componentName, String portName) {
    public static final Serializer<ComponentPortName> SER = SerializeUtils.of(ComponentPortName::serialize, ComponentPortName::deserialize);

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof ComponentPortName) {
            ComponentPortName other = (ComponentPortName)obj;
            return this.componentName.equals(other.componentName) && this.portName.equals(other.portName);
        }
        return false;
    }

    @Override
    public int hashCode() {
        return this.componentName.hashCode() ^ this.portName.hashCode();
    }

    @Override
    public String toString() {
        return "[" + this.componentName + " | " + this.portName + "]";
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128359_("component_name", this.componentName);
        tag.m_128359_("port_name", this.portName);
        return tag;
    }

    public static ComponentPortName deserialize(CompoundTag tag) {
        return new ComponentPortName(tag.m_128461_("component_name"), tag.m_128461_("port_name"));
    }
}

