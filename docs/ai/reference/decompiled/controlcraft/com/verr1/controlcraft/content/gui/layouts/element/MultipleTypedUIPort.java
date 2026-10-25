/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.List;
import net.minecraft.core.BlockPos;

public abstract class MultipleTypedUIPort
extends NetworkUIPort<List<Object>> {
    public final List<KeyWithType> kwt;
    private final BlockPos boundPos;

    public MultipleTypedUIPort(BlockPos boundPos, List<KeyWithType> kTypes) {
        this.kwt = kTypes;
        this.boundPos = boundPos;
    }

    @Override
    protected void consume(List<Object> data) {
        MultipleTypedUIPort.handleWrite(this.boundPos, this.kwt, data);
    }

    @Override
    protected List<Object> provide() {
        return MultipleTypedUIPort.handleRead(this.boundPos, this.kwt);
    }

    public static void handleWrite(BlockPos boundPos, List<KeyWithType> kTypes, List<Object> inputs) {
        int size = Math.min(kTypes.size(), inputs.size());
        for (int i = 0; i < size; ++i) {
            KeyWithType kType = kTypes.get(i);
            Object input = inputs.get(i);
            if (input == null || !input.getClass().isAssignableFrom(kType.type)) {
                input = kType.defaultValue;
            }
            Object finalInput = input;
            GenericUIFactory.boundBlockEntity(boundPos, INetworkHandle.class).ifPresent(be -> be.handler().writeClientBuffer(kType.key(), finalInput));
        }
    }

    public static List<Object> handleRead(BlockPos boundPos, List<KeyWithType> kTypes) {
        return kTypes.stream().map(kType -> GenericUIFactory.boundBlockEntity(boundPos, INetworkHandle.class).map(be -> be.handler().readClientBuffer(kType.key(), kType.type)).orElse(kType.defaultValue)).toList();
    }

    public List<NetworkKey> keys() {
        return this.kwt.stream().map(KeyWithType::key).toList();
    }

    @Override
    public final void writeGUI(List<Object> value) {
        this.writeGUIWithType(value.stream().map(v -> new ValueWithType(v, v == null ? Object.class : v.getClass())).toList());
    }

    protected abstract void writeGUIWithType(List<ValueWithType> var1);

    public record KeyWithType(NetworkKey key, Class<?> type, Object defaultValue) {
    }

    public record ValueWithType(Object value, Class<?> type) {
        public <T> T cast(Class<T> clazz) {
            if (clazz.isAssignableFrom(this.type)) {
                return clazz.cast(this.value);
            }
            throw new ClassCastException("Cannot cast " + this.value.getClass().getName() + " to " + clazz.getName());
        }
    }
}

