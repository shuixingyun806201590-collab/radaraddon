package com.verr1.taov.workers;

import com.google.common.collect.MapMaker;
import com.google.common.collect.Sets;
import com.verr1.taov.TaovMod;
import com.verr1.taov.annotations.Asynchronized;
import com.verr1.taov.annotations.Synchronized;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.foundation.ai.pathing.data.Grid;
import com.verr1.taov.foundation.ai.pathing.visprm.CellType;
import com.verr1.taov.unstable.util.LazyTicker;
import java.util.Iterator;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

public class NavalClearanceCacheWorker {
   private int radius = 8;
   private final ConcurrentMap<NavalClearanceCacheWorker.ChunkKey, NavalClearanceCacheWorker.ChunkData> cache = new MapMaker().concurrencyLevel(4).makeMap();
   private final Set<NavalClearanceCacheWorker.ScheduledArea> scheduledAreas = Sets.newConcurrentHashSet();
   private final LazyTicker cleaner = new LazyTicker(1200, this::clean);
   private final Queue<Runnable> scheduledTasks = new ConcurrentLinkedQueue<>();

   public Grid createUnfinishedGrid(IWorld world, NavalClearanceCacheWorker.ScheduledArea area) {
      int size = this.radius * 2 + 1;
      int startBlockX = (area.centerChunkX - this.radius) * 16;
      int startBlockZ = (area.centerChunkZ - this.radius) * 16;
      int endBlockX = (area.centerChunkX + this.radius) * 16 + 15;
      int endBlockZ = (area.centerChunkZ + this.radius) * 16 + 15;
      Grid grid = new Grid(startBlockX, startBlockZ, endBlockX - startBlockX + 1, endBlockZ - startBlockZ + 1);

      for (int x = startBlockX; x <= endBlockX; x++) {
         for (int z = startBlockZ; z <= endBlockZ; z++) {
            CellType type = world.getDepth(x, z) > 2 ? CellType.WATER : CellType.OBSTACLE;
            grid.setWorld(x, z, type);
         }
      }

      return grid;
   }

   private void clean() {
      long now = System.currentTimeMillis();
      Iterator<Entry<NavalClearanceCacheWorker.ChunkKey, NavalClearanceCacheWorker.ChunkData>> iterator = this.cache.entrySet().iterator();

      while (iterator.hasNext()) {
         Entry<NavalClearanceCacheWorker.ChunkKey, NavalClearanceCacheWorker.ChunkData> entry = iterator.next();
         NavalClearanceCacheWorker.ChunkData data = entry.getValue();
         if (now - data.createdTime() > 600000L) {
            iterator.remove();
         }
      }
   }

   public void tick() {
      this.cleaner.tick();
      this.scheduleInternal();
   }

   public static int indexInternal(int row, int col, int cols) {
      return row * cols + col;
   }

   public void transferGrid(Grid finishedGrid, ResourceKey<Level> dimension) {
      int startChunkX = finishedGrid.worldX / 16;
      int startChunkZ = finishedGrid.worldZ / 16;

      for (int chunkX = 0; chunkX < finishedGrid.cols() / 16; chunkX++) {
         for (int chunkZ = 0; chunkZ < finishedGrid.rows() / 16; chunkZ++) {
            short[] clearances = new short[256];

            for (int localX = 0; localX < 16; localX++) {
               for (int localZ = 0; localZ < 16; localZ++) {
                  int worldX = (startChunkX + chunkX) * 16 + localX;
                  int worldZ = (startChunkZ + chunkZ) * 16 + localZ;
                  int clearance = finishedGrid.getClearanceWorld(worldX, worldZ);
                  clearances[indexInternal(localX, localZ, 16)] = (short)clearance;
               }
            }

            NavalClearanceCacheWorker.ChunkKey key = new NavalClearanceCacheWorker.ChunkKey(
               dimension, ChunkPos.m_45589_(startChunkX + chunkX, startChunkZ + chunkZ)
            );
            NavalClearanceCacheWorker.ChunkData data = new NavalClearanceCacheWorker.ChunkData(startChunkX + chunkX, startChunkZ + chunkZ, clearances);
            this.cache.put(key, data);
         }
      }
   }

   public boolean isScheduled(int chunkX, int chunkZ) {
      return this.scheduledAreas.stream().anyMatch(sa -> sa.includes(chunkX, chunkZ));
   }

   @Asynchronized
   public void scheduleRecacheIfUnpresent(int worldX, int worldZ, int radius, IWorld world) {
      int centerChunkX = worldX >> 4;
      int centerChunkZ = worldZ >> 4;
      if (!this.isScheduled(centerChunkX, centerChunkZ)) {
         TaovMod.LOGGER.debug("Scheduling naval clearance recache at world ({}, {}) with radius {}", new Object[]{worldX, worldZ, radius});
         NavalClearanceCacheWorker.ScheduledArea area = new NavalClearanceCacheWorker.ScheduledArea(centerChunkX, centerChunkZ, radius);
         this.scheduledAreas.add(area);
         Runnable task = () -> {
            Grid unfinishedGrid = this.createUnfinishedGrid(world, area);
            CompletableFuture.runAsync(() -> {
               unfinishedGrid.computeClearance();
               unfinishedGrid.outputClearanceAsImage();
               this.transferGrid(unfinishedGrid, world.dimension());
               this.scheduledAreas.remove(area);
               TaovMod.LOGGER.debug("Completed naval clearance recache at world ({}, {})", worldX, worldZ);
            });
         };
         this.scheduledTasks.add(task);
      }
   }

   @Synchronized
   private void scheduleInternal() {
      Runnable task;
      while ((task = this.scheduledTasks.poll()) != null) {
         task.run();
      }
   }

   @Asynchronized
   public NavalClearanceCacheWorker.ClearanceGetResult getAsync(int worldX, int worldZ, IWorld world) {
      NavalClearanceCacheWorker.ChunkKey key = NavalClearanceCacheWorker.ChunkKey.of(world.dimension(), worldX >> 4, worldZ >> 4);
      NavalClearanceCacheWorker.ChunkData data = this.cache.get(key);
      if (data != null) {
         int clearance = data.get(worldX, worldZ);
         return new NavalClearanceCacheWorker.ClearanceGetResult(clearance, NavalClearanceCacheWorker.ClearanceGetStatus.CACHE_HIT);
      } else {
         this.scheduleRecacheIfUnpresent(worldX, worldZ, this.radius, world);
         return new NavalClearanceCacheWorker.ClearanceGetResult(-1, NavalClearanceCacheWorker.ClearanceGetStatus.CACHE_MISS);
      }
   }

   public static class ChunkData {
      private final int chunkX;
      private final int chunkZ;
      private final short[] clearances = new short[256];
      private boolean encounterUpdates = false;
      private final long createdTime = System.currentTimeMillis();

      ChunkData(int chunkX, int chunkZ, short[] clearances) {
         this.chunkX = chunkX;
         this.chunkZ = chunkZ;
         if (clearances.length != 256) {
            throw new IllegalArgumentException("Clearance array must be of length 256");
         } else {
            System.arraycopy(clearances, 0, this.clearances, 0, clearances.length);
         }
      }

      public int get(int x, int z) {
         return this.clearances[NavalClearanceCacheWorker.indexInternal(x & 15, z & 15, 16)];
      }

      public long createdTime() {
         return this.createdTime;
      }

      public boolean isDirty() {
         return this.encounterUpdates;
      }

      public void setDirty() {
         this.encounterUpdates = true;
      }
   }

   public static record ChunkKey(ResourceKey<Level> dimension, long chunkPos) {
      public static NavalClearanceCacheWorker.ChunkKey of(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
         return new NavalClearanceCacheWorker.ChunkKey(dimension, ChunkPos.m_45589_(chunkX, chunkZ));
      }
   }

   public static record ClearanceGetResult(int value, NavalClearanceCacheWorker.ClearanceGetStatus status) {
      public static final NavalClearanceCacheWorker.ClearanceGetResult MISS = new NavalClearanceCacheWorker.ClearanceGetResult(
         -1, NavalClearanceCacheWorker.ClearanceGetStatus.CACHE_MISS
      );

      @Override
      public String toString() {
         return "ClearanceGetResult{value=" + this.value + ", status=" + this.status + "}";
      }
   }

   public static enum ClearanceGetStatus {
      CACHE_HIT,
      CACHE_MISS;
   }

   public static record ScheduledArea(int centerChunkX, int centerChunkZ, int radius) {
      public boolean includes(int chunkX, int chunkZ) {
         return Math.abs(chunkX - this.centerChunkX) <= this.radius && Math.abs(chunkZ - this.centerChunkZ) <= this.radius;
      }

      @Override
      public boolean equals(Object o) {
         if (o != null && this.getClass() == o.getClass()) {
            NavalClearanceCacheWorker.ScheduledArea that = (NavalClearanceCacheWorker.ScheduledArea)o;
            return this.centerChunkX == that.centerChunkX && this.centerChunkZ == that.centerChunkZ;
         } else {
            return false;
         }
      }

      @Override
      public int hashCode() {
         return Objects.hash(this.centerChunkX, this.centerChunkZ);
      }
   }
}
