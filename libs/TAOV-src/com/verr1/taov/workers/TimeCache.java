package com.verr1.taov.workers;

public class TimeCache {
   private static long cachedTime = System.currentTimeMillis();

   public static void tick() {
      cachedTime = System.currentTimeMillis();
   }

   public static long time() {
      return cachedTime;
   }
}
