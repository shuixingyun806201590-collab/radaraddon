package com.verr1.taov.blocks.ai_air;

import com.verr1.taov.unstable.util.LazyTicker;
import com.verr1.taov.workers.TimeCache;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public class SharedAIData {
   public static final SharedAIData AIR = new SharedAIData();
   public static final SharedAIData NAVAL = new SharedAIData();
   private final Map<Long, SharedAIData.LockEntry> LOCKED_TO = new HashMap<>();
   private final Map<Long, Map<Long, SharedAIData.LockEntry>> LOCKED_BY = new HashMap<>();
   private final LazyTicker CLEANER = new LazyTicker(20, this::removeExpired);

   public void removeExpired() {
      this.LOCKED_TO.values().removeIf(le -> TimeCache.time() - le.timestamp > 5000L);
      this.LOCKED_BY.values().forEach(set -> set.values().removeIf(le -> TimeCache.time() - le.timestamp > 5000L));
      this.LOCKED_BY.values().removeIf(Map::isEmpty);
   }

   public void locking(long targetId, long selfId) {
      this.LOCKED_TO.computeIfAbsent(selfId, k -> new SharedAIData.LockEntry()).update(targetId);
      this.LOCKED_BY.computeIfAbsent(targetId, k -> new HashMap<>()).computeIfAbsent(selfId, k -> new SharedAIData.LockEntry()).update(selfId);
   }

   public int lockedByCount(long targetId) {
      Map<Long, SharedAIData.LockEntry> lockers = this.LOCKED_BY.get(targetId);
      return lockers == null ? 0 : lockers.size();
   }

   public Map<Long, Integer> lockMap() {
      Map<Long, Integer> result = new HashMap<>();
      this.LOCKED_BY.forEach((key, value) -> result.put(key, value.size()));
      return result;
   }

   public static void allTick() {
      AIR.tick();
      NAVAL.tick();
   }

   public void tick() {
      this.CLEANER.tick();
   }

   public static class LockEntry {
      long id = -1L;
      long timestamp = 0L;

      public void update(long targetId) {
         this.id = targetId;
         this.timestamp = TimeCache.time();
      }

      @Override
      public boolean equals(Object o) {
         if (o != null && this.getClass() == o.getClass()) {
            SharedAIData.LockEntry lockEntry = (SharedAIData.LockEntry)o;
            return this.id == lockEntry.id;
         } else {
            return false;
         }
      }

      @Override
      public int hashCode() {
         return Objects.hashCode(this.id);
      }
   }
}
