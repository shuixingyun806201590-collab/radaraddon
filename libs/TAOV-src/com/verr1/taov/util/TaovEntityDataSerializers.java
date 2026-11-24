package com.verr1.taov.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import org.jetbrains.annotations.NotNull;

public class TaovEntityDataSerializers {
   public static final EntityDataSerializer<List<Long>> LONG_LIST = ofList(EntityDataSerializers.f_244073_);

   public static <T> EntityDataSerializer<List<T>> ofList(final EntityDataSerializer<T> elementSerializer) {
      return new EntityDataSerializer<List<T>>() {
         public void write(@NotNull FriendlyByteBuf buf, @NotNull List<T> list) {
            int size = list.size();
            buf.writeInt(size);

            for (T l : list) {
               elementSerializer.m_6856_(buf, l);
            }
         }

         @NotNull
         public List<T> read(@NotNull FriendlyByteBuf buf) {
            List<T> result = new ArrayList<>();
            int size = buf.readInt();

            for (int i = 0; i < size; i++) {
               result.add((T)elementSerializer.m_6709_(buf));
            }

            return result;
         }

         @NotNull
         public List<T> copy(@NotNull List<T> list) {
            return list.stream().toList();
         }
      };
   }

   public static void register() {
      EntityDataSerializers.m_135050_(LONG_LIST);
   }
}
