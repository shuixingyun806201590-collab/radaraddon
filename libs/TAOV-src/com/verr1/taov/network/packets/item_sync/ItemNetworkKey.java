package com.verr1.taov.network.packets.item_sync;

import com.verr1.controlcraft.utils.Serializer;
import java.util.Objects;

public class ItemNetworkKey<T> {
   private final String tagKey;
   private final Class<T> clazz;
   private final Serializer<T> serializer;

   public ItemNetworkKey(String tagKey, Class<T> clazz, Serializer<T> serializer) {
      this.tagKey = tagKey;
      this.clazz = clazz;
      this.serializer = serializer;
   }

   public String tagKey() {
      return this.tagKey;
   }

   public Class<T> clazz() {
      return this.clazz;
   }

   public Serializer<T> serializer() {
      return this.serializer;
   }

   @Override
   public boolean equals(Object o) {
      if (o != null && this.getClass() == o.getClass()) {
         ItemNetworkKey<?> that = (ItemNetworkKey<?>)o;
         return Objects.equals(this.tagKey, that.tagKey);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hashCode(this.tagKey);
   }
}
