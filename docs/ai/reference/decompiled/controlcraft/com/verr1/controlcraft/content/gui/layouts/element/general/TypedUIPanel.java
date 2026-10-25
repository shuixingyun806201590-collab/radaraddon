/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.content.gui.layouts.element.general;

import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.controlcraft.foundation.api.delegate.IRemoteDevice;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import net.minecraft.core.BlockPos;

public abstract class TypedUIPanel<T>
extends NetworkUIPort<T> {
    private final BlockPos boundPos;
    private final NetworkKey key;
    private final T defaultValue;

    public TypedUIPanel(BlockPos boundPos, NetworkKey key, Class<T> dataType, T defaultValue) {
        this.boundPos = boundPos;
        this.key = key;
        this.defaultValue = defaultValue;
    }

    protected void trigger() {
        T input = this.readGUI();
        GenericUIFactory.boundBlockEntity(this.boundPos, IRemoteDevice.class).map(IRemoteDevice::panel).ifPresent(be -> {
            if (input != null) {
                be.request(input, this.boundPos, this.key);
            }
        });
    }

    @Override
    protected void consume(T data) {
    }

    @Override
    protected T provide() {
        return this.defaultValue;
    }

    @Override
    public abstract T readGUI();

    @Override
    public final void writeGUI(T value) {
    }
}

