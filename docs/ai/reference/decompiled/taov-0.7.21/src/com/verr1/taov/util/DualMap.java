package com.verr1.taov.util;

import java.util.HashMap;
import java.util.Map;

public class DualMap<U, V> {
   private final Map<U, V> a2b = new HashMap<>();
   private final Map<V, U> b2a = (Map<V, U>)(new HashMap<>());

   public V getForward(U a) {
      return this.a2b.get(a);
   }

   public U getBackward(V b) {
      return this.b2a.get(b);
   }

   public void put(U a, V b) {
      this.a2b.remove(a);
      this.b2a.remove(b);
      this.a2b.put(a, b);
      this.b2a.put(b, a);
   }

   public void removeForward(U a) {
      V b = this.a2b.remove(a);
      if (b != null) {
         this.b2a.remove(b);
      }
   }

   public void removeBackward(V b) {
      U a = this.b2a.remove(b);
      if (a != null) {
         this.a2b.remove(a);
      }
   }
}
