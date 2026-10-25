package com.verr1.taov.foundation.client;

import com.verr1.taov.foundation.client.api.SimpleTickObject;
import com.verr1.taov.workers.TimeCache;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ExpirableObjectHandler<T extends SimpleTickObject> {
   protected final Map<Object, ExpirableObjectHandler.ObjectEntry<T>> objects = new ConcurrentHashMap<>();

   public void tick() {
      this.objects.values().forEach(ExpirableObjectHandler.ObjectEntry::tick);
      this.objects.values().removeIf(ExpirableObjectHandler.ObjectEntry::expired);
   }

   public void activateObject(Object key, T object, int life) {
      this.objects.put(key, new ExpirableObjectHandler.ObjectEntry<>((long)life, object));
   }

   public static class ObjectEntry<T extends SimpleTickObject> {
      T object;
      long spawn = TimeCache.time();
      final long life;

      public ObjectEntry(long life, T object) {
         this.life = life;
         this.object = object;
      }

      public boolean expired() {
         return TimeCache.time() - this.spawn > this.life * 50L || this.object.expired();
      }

      public void tick() {
         this.object.tick();
      }
   }
}
