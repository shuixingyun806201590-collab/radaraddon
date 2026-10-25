/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.server.level.ServerPlayer
 */
package com.verr1.controlcraft.foundation.network.remote;

import com.verr1.controlcraft.utils.Serializer;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

public class RemotePort<T> {
    protected Class<T> type;
    protected BiConsumer<ServerPlayer, T> task;
    protected Function<T, CompoundTag> serializer;
    protected Function<CompoundTag, T> deserializer;

    protected RemotePort(Class<T> type, BiConsumer<ServerPlayer, T> task, Function<T, CompoundTag> serializer, Function<CompoundTag, T> deserializer) {
        this.type = type;
        this.task = task;
        this.serializer = serializer;
        this.deserializer = deserializer;
    }

    public static <T> RemotePort<T> of(Class<T> type, Consumer<T> task, Serializer<T> serializer) {
        return new RemotePort<Object>(type, ($, t) -> task.accept(t), serializer::serializeNullable, serializer::deserializeNullable);
    }

    public static <T> RemotePort<T> of(Class<T> type, BiConsumer<ServerPlayer, T> task, Serializer<T> serializer) {
        return new RemotePort<Object>(type, task, serializer::serializeNullable, serializer::deserializeNullable);
    }

    public CompoundTag serialize(Object input) {
        if (!this.type.isInstance(input)) {
            return new CompoundTag();
        }
        return this.serializer.apply(this.type.cast(input));
    }

    public void accept(ServerPlayer sender, Object object) {
        if (!this.type.isInstance(object)) {
            return;
        }
        this.task.accept(sender, (ServerPlayer)this.type.cast(object));
    }

    public T deserialize(CompoundTag tag) {
        return this.deserializer.apply(tag);
    }
}

