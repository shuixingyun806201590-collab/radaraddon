package com.verr1.taov.unstable.ai.core;

import java.util.Objects;
import org.joml.Vector3dc;

public record Address<T>(String key, Class<T> clazz) {
   public static Address<Vector3dc> ofVector3dc(String key) {
      return new Address<>(key, Vector3dc.class);
   }

   @Override
   public boolean equals(Object object) {
      if (this == object) {
         return true;
      } else {
         return !(object instanceof Address<?> address) ? false : Objects.equals(this.key, address.key) && Objects.equals(this.clazz, address.clazz);
      }
   }

   @Override
   public int hashCode() {
      return Objects.hash(this.key, this.clazz);
   }
}
