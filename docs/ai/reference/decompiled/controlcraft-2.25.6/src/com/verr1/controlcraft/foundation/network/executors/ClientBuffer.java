package com.verr1.controlcraft.foundation.network.executors;

import com.verr1.controlcraft.foundation.api.Slot;
import com.verr1.controlcraft.foundation.data.constraint.ConnectContext;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class ClientBuffer<T> implements Slot<CompoundTag> {
   public static Supplier<ClientBuffer<Double>> DOUBLE = () -> new ClientBuffer<>(SerializeUtils.DOUBLE, Double.class);
   public static Supplier<ClientBuffer<Float>> FLOAT = () -> new ClientBuffer<>(SerializeUtils.FLOAT, Float.class);
   public static Supplier<ClientBuffer<Boolean>> BOOLEAN = () -> new ClientBuffer<>(SerializeUtils.BOOLEAN, Boolean.class);
   public static Supplier<ClientBuffer<String>> STRING = () -> new ClientBuffer<>(SerializeUtils.STRING, String.class);
   public static Supplier<ClientBuffer<Integer>> INT = () -> new ClientBuffer<>(SerializeUtils.INT, Integer.class);
   public static Supplier<ClientBuffer<Long>> LONG = () -> new ClientBuffer<>(SerializeUtils.LONG, Long.class);
   public static Supplier<ClientBuffer<Vector3d>> VECTOR3D = () -> new ClientBuffer<>(SerializeUtils.VECTOR3D, Vector3d.class);
   public static Supplier<ClientBuffer<Vector3dc>> VECTOR3DC = () -> new ClientBuffer<>(SerializeUtils.VECTOR3DC, Vector3dc.class);
   public static Supplier<ClientBuffer<ConnectContext>> CONNECT_CONTEXT = () -> new ClientBuffer<>(SerializeUtils.CONNECT_CONTEXT, ConnectContext.class);
   public static Supplier<ClientBuffer<CompoundTag>> UNIT = () -> new ClientBuffer<>(SerializeUtils.UNIT, CompoundTag.class);
   @Nullable
   T buffer;
   Class<T> clazz;
   boolean isDirty = false;
   @NotNull
   Serializer<T> serializer;

   public ClientBuffer(@NotNull Serializer<T> serializer, Class<T> clazz) {
      this.serializer = serializer;
      this.clazz = clazz;
   }

   public static <T extends Enum<?>> ClientBuffer<T> ofEnum(Class<T> enumClass) {
      return new ClientBuffer<>(SerializeUtils.ofEnum(enumClass), enumClass);
   }

   public Class<T> getClazz() {
      return this.clazz;
   }

   @Nullable
   public T getBuffer() {
      return this.buffer;
   }

   public boolean isDirty() {
      return this.isDirty;
   }

   public void setDirty() {
      this.isDirty = true;
   }

   public void setBuffer(@Nullable T buffer) {
      this.buffer = buffer;
   }

   public CompoundTag get() {
      return this.serializer.serializeNullable(this.buffer);
   }

   public void set(CompoundTag tag) {
      this.isDirty = false;
      this.buffer = this.serializer.deserialize(tag);
   }
}
