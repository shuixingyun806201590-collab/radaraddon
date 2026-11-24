package com.verr1.taov.experimental_island.debug;

import com.verr1.taov.experimental_island.domain.IslandId;
import java.util.ArrayDeque;
import java.util.List;

public final class IslandDebugSession {
   private final IslandId islandId;
   private final int capacity;
   private final ArrayDeque<IslandDebugEvent> recentEvents = new ArrayDeque<>();

   public IslandDebugSession(IslandId islandId, int capacity) {
      this.islandId = islandId;
      this.capacity = Math.max(16, capacity);
   }

   public IslandId islandId() {
      return this.islandId;
   }

   public synchronized void append(IslandDebugEvent event) {
      while (this.recentEvents.size() >= this.capacity) {
         this.recentEvents.removeFirst();
      }

      this.recentEvents.addLast(event);
   }

   public synchronized List<IslandDebugEvent> recentEvents() {
      return List.copyOf(this.recentEvents);
   }

   public synchronized void clear() {
      this.recentEvents.clear();
   }
}
