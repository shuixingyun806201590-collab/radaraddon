package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.NetworkUIPort;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import java.util.List;
import net.minecraft.core.BlockPos;

public abstract class MultipleTypedUIPort extends NetworkUIPort<List<Object>> {
   public final List<MultipleTypedUIPort.KeyWithType> kwt;
   private final BlockPos boundPos;

   public MultipleTypedUIPort(BlockPos boundPos, List<MultipleTypedUIPort.KeyWithType> kTypes) {
      this.kwt = kTypes;
      this.boundPos = boundPos;
   }

   protected void consume(List<Object> data) {
      handleWrite(this.boundPos, this.kwt, data);
   }

   protected List<Object> provide() {
      return handleRead(this.boundPos, this.kwt);
   }

   public static void handleWrite(BlockPos boundPos, List<MultipleTypedUIPort.KeyWithType> kTypes, List<Object> inputs) {
      int size = Math.min(kTypes.size(), inputs.size());

      for (int i = 0; i < size; i++) {
         MultipleTypedUIPort.KeyWithType kType = kTypes.get(i);
         Object input = inputs.get(i);
         if (input == null || !input.getClass().isAssignableFrom(kType.type)) {
            input = kType.defaultValue;
         }

         Object finalInput = input;
         GenericUIFactory.boundBlockEntity(boundPos, INetworkHandle.class).ifPresent(be -> be.handler().writeClientBuffer(kType.key(), finalInput));
      }
   }

   public static List<Object> handleRead(BlockPos boundPos, List<MultipleTypedUIPort.KeyWithType> kTypes) {
      return kTypes.stream()
         .map(
            kType -> GenericUIFactory.boundBlockEntity(boundPos, INetworkHandle.class)
                  .map(be -> be.handler().readClientBuffer(kType.key(), kType.type))
                  .orElse(kType.defaultValue)
         )
         .toList();
   }

   public List<NetworkKey> keys() {
      return this.kwt.stream().map(MultipleTypedUIPort.KeyWithType::key).toList();
   }

   public final void writeGUI(List<Object> value) {
      this.writeGUIWithType(value.stream().map(v -> new MultipleTypedUIPort.ValueWithType(v, v == null ? Object.class : v.getClass())).toList());
   }

   protected abstract void writeGUIWithType(List<MultipleTypedUIPort.ValueWithType> var1);

   public static record KeyWithType(NetworkKey key, Class<?> type, Object defaultValue) {
   }

   public static record ValueWithType(Object value, Class<?> type) {
      public <T> T cast(Class<T> clazz) {
         if (clazz.isAssignableFrom(this.type)) {
            return clazz.cast(this.value);
         } else {
            throw new ClassCastException("Cannot cast " + this.value.getClass().getName() + " to " + clazz.getName());
         }
      }
   }
}
