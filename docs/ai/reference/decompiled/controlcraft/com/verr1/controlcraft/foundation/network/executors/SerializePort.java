/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 */
package com.verr1.controlcraft.foundation.network.executors;

import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.utils.Serializer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;

public class SerializePort<T>
extends CompoundTagPort {
    private SerializePort(Supplier<T> supplier, Consumer<T> consumer, Serializer<T> serializer) {
        super(() -> serializer.serialize(supplier.get()), tag -> consumer.accept(serializer.deserialize((CompoundTag)tag)));
    }

    private SerializePort(Supplier<T> supplier, Consumer<T> consumer, Serializer<T> serializer, T defaultValue) {
        super(() -> serializer.serialize(supplier.get()), tag -> consumer.accept(serializer.deserializeOrElse((CompoundTag)tag, defaultValue)));
    }

    public static <T> SerializePort<T> of(Supplier<T> supplier, Consumer<T> consumer, Serializer<T> serializer) {
        return new SerializePort<T>(supplier, consumer, serializer);
    }

    public static <T> SerializePort<T> of(Supplier<T> supplier, Consumer<T> consumer, Serializer<T> serializer, T defaultValue) {
        return new SerializePort<T>(supplier, consumer, serializer, defaultValue);
    }
}

