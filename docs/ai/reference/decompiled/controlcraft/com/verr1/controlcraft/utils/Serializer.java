/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  javax.annotation.Nullable
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.utils;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public interface Serializer<T> {
    default public CompoundTag serializeNullable(@Nullable T obj) {
        return obj == null ? new CompoundTag() : this.serialize(obj);
    }

    @Nullable
    default public T deserializeNullable(CompoundTag tag) {
        return tag.m_128456_() ? null : (T)this.deserialize(tag);
    }

    public CompoundTag serialize(@NotNull T var1);

    @NotNull
    public T deserialize(CompoundTag var1);

    default public T deserializeOrElse(CompoundTag tag, T orElse) {
        if (tag.m_128456_()) {
            return orElse;
        }
        return this.deserialize(tag);
    }
}

