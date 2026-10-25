/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import net.minecraft.core.BlockPos;

public abstract class TypedUIPort<T>
extends NetworkUIPort<T> {
    private final NetworkKey key;
    private final BlockPos boundPos;
    private final Class<T> dataType;
    private final T defaultValue;

    public TypedUIPort(BlockPos boundPos, NetworkKey key, Class<T> dataType, T defaultValue) {
        this.boundPos = boundPos;
        this.dataType = dataType;
        this.defaultValue = defaultValue;
        this.key = key;
    }

    @Override
    protected void consume(T data) {
        GenericUIFactory.boundBlockEntity(this.boundPos, INetworkHandle.class).ifPresent(be -> be.handler().writeClientBuffer(this.key, data, this.dataType));
    }

    @Override
    protected T provide() {
        return (T)GenericUIFactory.boundBlockEntity(this.boundPos, INetworkHandle.class).map(be -> be.handler().readClientBuffer(this.key, this.dataType)).orElse(this.defaultValue);
    }

    public NetworkKey key() {
        return this.key;
    }
}

