/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port.inout;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.sources.MultiSink;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public class MultiOutputLinkPort
extends BlockLinkPort {
    private int size = 1;

    public MultiOutputLinkPort() {
        super(new MultiSink(1));
    }

    public void setSize(int size) {
        if (size == this.size || size <= 0) {
            return;
        }
        this.size = size;
        this.recreate();
    }

    public List<Double> peek() {
        return this.__raw().peekInput();
    }

    public int size() {
        return this.size;
    }

    public double peek(int index) {
        return this.__raw().peekInput(index);
    }

    public void addChannel() {
        this.setSize(this.size + 1);
    }

    public void removeChannel() {
        this.setSize(this.size - 1);
    }

    @Override
    public NamedComponent create() {
        return new MultiSink(this.size);
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("size", SerializeUtils.INT.serialize(this.size)).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        this.setSize(SerializeUtils.INT.deserialize(tag.m_128469_("size")));
        super.deserialize(tag.m_128469_("blp"));
    }
}

