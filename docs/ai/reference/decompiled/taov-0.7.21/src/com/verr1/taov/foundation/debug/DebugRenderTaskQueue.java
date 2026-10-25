package com.verr1.taov.foundation.debug;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class DebugRenderTaskQueue {
   private static final Queue<Runnable> QUEUE = new ConcurrentLinkedQueue<>();

   public static void post(Runnable task) {
      QUEUE.add(task);
   }

   public static void flush() {
      Runnable task;
      while ((task = QUEUE.poll()) != null) {
         task.run();
      }
   }
}
