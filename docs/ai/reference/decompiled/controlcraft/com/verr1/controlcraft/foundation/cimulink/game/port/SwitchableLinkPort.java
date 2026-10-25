/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.cimulink.game.port;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;

public abstract class SwitchableLinkPort<T extends Enum<?>>
extends BlockLinkPort {
    private final Serializer<T> TYPE = SerializeUtils.ofEnum(this.clazz());
    private T currentType;
    private final Function<T, NamedComponent> factory;

    protected SwitchableLinkPort(T defaultValue, Function<T, NamedComponent> factory) {
        super(factory.apply(defaultValue));
        this.currentType = defaultValue;
        this.factory = factory;
    }

    protected abstract Class<T> clazz();

    public void setCurrentType(T type) {
        if (type == this.currentType) {
            return;
        }
        this.currentType = type;
        this.recreate();
    }

    public T getCurrentType() {
        return this.currentType;
    }

    @Override
    public NamedComponent create() {
        return this.factory.apply(this.currentType);
    }

    @Override
    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("blp", super.serialize()).withCompound("current_type", this.TYPE.serializeNullable(this.currentType)).build();
    }

    @Override
    public void deserialize(CompoundTag tag) {
        this.setCurrentType((Enum)this.TYPE.deserialize(tag.m_128469_("current_type")));
        super.deserialize(tag.m_128469_("blp"));
    }
}

