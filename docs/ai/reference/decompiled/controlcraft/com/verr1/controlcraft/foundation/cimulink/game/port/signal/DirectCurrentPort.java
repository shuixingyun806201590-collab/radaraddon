/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.signal;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.DirectCurrent;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.ICompilable;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;

public class DirectCurrentPort
extends BlockLinkPort
implements ICompilable<DirectCurrent> {
    public DirectCurrentPort() {
        super(new DirectCurrent(0.0));
    }

    public void setValue(double value) {
        ((DirectCurrent)this.__raw()).setDc(value);
    }

    public double getValue() {
        return ((DirectCurrent)this.__raw()).dc();
    }

    @Override
    public NamedComponent create() {
        return new DirectCurrent(0.0);
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("dc", SerializeUtils.DOUBLE.serialize(this.getValue())).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        this.setValue(SerializeUtils.DOUBLE.deserialize(tag.m_128469_("dc")));
        super.deserialize(tag.m_128469_("blp"));
    }

    @Override
    public DirectCurrent component() {
        return (DirectCurrent)this.__raw();
    }

    @Override
    public Factory<DirectCurrent> factory() {
        return CimulinkFactory.DC;
    }
}

