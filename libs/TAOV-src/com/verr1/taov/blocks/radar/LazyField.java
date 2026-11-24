package com.verr1.taov.blocks.radar;

import com.verr1.controlcraft.utils.Serializer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class LazyField<T> {
   public static final Function<Double, LazyField.EqualPredicate<Double>> DOUBLE_COMP = th -> (t1, t2) -> Math.abs(t1 - t2) < th;
   public static final Function<Double, LazyField.EqualPredicate<Vector3dc>> VEC_DIR_COMP = th -> (t1, t2) -> t1.sub(t2, new Vector3d()).lengthSquared() < th;
   T data;
   LazyField.EqualPredicate<T> changed;
   Serializer<T> serializer;
   boolean isDirty = false;

   public void setDirty(boolean dirty) {
      this.isDirty = dirty;
   }

   public LazyField(LazyField.EqualPredicate<T> changed, Serializer<T> serializer, T initialValue) {
      this.data = initialValue;
      this.changed = changed;
      this.serializer = serializer;
   }

   public void update(T data) {
      if (this.data == null || !this.changed.isEqual(this.data, data)) {
         this.data = data;
         this.isDirty = true;
      }
   }

   public T peek() {
      return this.data;
   }

   public void writeToTag(String key, CompoundTag tag) {
      if (this.isDirty) {
         this.writeAllToTag(key, tag);
      }
   }

   public void readFromTag(String key, CompoundTag tag) {
      if (tag.m_128441_(key)) {
         this.data = (T)this.serializer.deserialize(tag.m_128469_(key));
      }
   }

   public void writeAllToTag(String key, CompoundTag tag) {
      tag.m_128365_(key, this.serializer.serialize(this.data));
   }

   public boolean isDirty() {
      return this.isDirty;
   }

   public void unsetDirty() {
      this.isDirty = false;
   }

   public interface EqualPredicate<T> {
      boolean isEqual(T var1, T var2);
   }
}
