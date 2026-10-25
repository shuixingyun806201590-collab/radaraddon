package com.verr1.controlcraft.utils;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public interface Serializer<T> {
   default CompoundTag serializeNullable(@Nullable T obj) {
      return obj == null ? new CompoundTag() : this.serialize(obj);
   }

   @Nullable
   default T deserializeNullable(CompoundTag tag) {
      return tag.m_128456_() ? null : this.deserialize(tag);
   }

   CompoundTag serialize(@NotNull T var1);

   @NotNull
   T deserialize(CompoundTag var1);

   default T deserializeOrElse(CompoundTag tag, T orElse) {
      return tag.m_128456_() ? orElse : this.deserialize(tag);
   }
}
