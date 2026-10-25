package com.verr1.taov.events.game_events;

import com.verr1.taov.workers.TimeCache;
import java.lang.reflect.Field;

public class TestEventBus {
   private static void setTime(long time) {
      try {
         Field field = TimeCache.class.getDeclaredField("cachedTime");
         field.setAccessible(true);
         field.set(null, time);
      } catch (Exception var3) {
         var3.printStackTrace();
      }
   }

   public static void main(String[] args) throws Exception {
      TaovGameEventBus bus = new TaovGameEventBus();
      Object token = new Object();
      System.out.println("--- Test 1: Basic Registration ---");
      setTime(1000L);
      bus.activateListener(token, new TestEventBus.TestListener("L1"));
      bus.fireEvent(new TestEventBus.TestEvent("Event 1"));
      System.out.println("\n--- Test 2: Update Listener Target (Same Class) ---");
      setTime(2000L);
      bus.activateListener(token, new TestEventBus.TestListener("L2"));
      bus.fireEvent(new TestEventBus.TestEvent("Event 2"));
      System.out.println("\n--- Test 3: Update Listener Target (Different Class) ---");
      setTime(3000L);
      bus.activateListener(token, new TestEventBus.OtherListener("O1"));
      bus.fireEvent(new TestEventBus.TestEvent("Event 3"));
      System.out.println("\n--- Test 4: Expiration ---");
      setTime(9000L);
      bus.tick();
      bus.fireEvent(new TestEventBus.TestEvent("Event 4"));
      System.out.println("Done.");
   }

   public static class OtherListener {
      private final String name;

      public OtherListener(String name) {
         this.name = name;
      }

      @EventListener
      public void onTestEvent(TestEventBus.TestEvent event) {
         System.out.println("[Other:" + this.name + "] Received event: " + event.getMessage());
      }
   }

   public static class TestEvent extends GameEvent {
      private final String message;

      public TestEvent(String message) {
         this.message = message;
      }

      public String getMessage() {
         return this.message;
      }
   }

   public static class TestListener {
      private final String name;

      public TestListener(String name) {
         this.name = name;
      }

      @EventListener
      public void onTestEvent(TestEventBus.TestEvent event) {
         System.out.println("[" + this.name + "] Received event: " + event.getMessage());
      }
   }
}
