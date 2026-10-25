package com.verr1.taov.workers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

public class ChunkLoader {
   public static final TicketType<Long> CHUNK_LOAD_TICKET = TicketType.m_9462_("shaolib:chunk_load", Long::compareTo);
   private static final Map<ResourceKey<Level>, ChunkLoader> managers = new ConcurrentHashMap<>();
   private static final long EXPIRATION_TIME_MS = 10000L;
   private final Map<ChunkPos, ChunkLoader.ChunkEntry> forcedChunks = new ConcurrentHashMap<>();
   public final ServerLevel serverLevel;

   public static ChunkLoader getManagerForLevel(ServerLevel level) {
      return managers.computeIfAbsent(level.m_46472_(), k -> new ChunkLoader(level));
   }

   public static void onServerTick(ServerTickEvent event) {
      if (event.phase == Phase.START) {
         event.getServer().m_129785_().iterator().forEachRemaining(world -> getManagerForLevel(world).checkExpiredChunks());
      }
   }

   public ChunkLoader(ServerLevel level) {
      this.serverLevel = level;
   }

   public void addOrUpdateChunkPos(int chunkX, int chunkZ, int range) {
      ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
      if (this.forcedChunks.containsKey(chunkPos)) {
         this.forcedChunks.computeIfPresent(chunkPos, (key, entry) -> {
            entry.expirationTime = System.currentTimeMillis() + 10000L;
            return (ChunkLoader.ChunkEntry)entry;
         });
      } else if (this.serverLevel.m_7726_().m_5563_(chunkPos.f_45578_, chunkPos.f_45579_) || isChunkGenerated(this.serverLevel, chunkPos)) {
         long holderId = chunkPos.m_45588_();
         long newExpiration = System.currentTimeMillis() + 10000L;
         this.serverLevel.m_7726_().addRegionTicket(CHUNK_LOAD_TICKET, chunkPos, range, holderId, false);
         this.forcedChunks.put(chunkPos, new ChunkLoader.ChunkEntry(holderId, newExpiration, range));
      }
   }

   public static boolean isChunkGenerated(ServerLevel level, ChunkPos chunkPos) {
      return level.m_7232_(chunkPos.f_45578_, chunkPos.f_45579_);
   }

   public void checkExpiredChunks() {
      long currentTime = System.currentTimeMillis();
      this.forcedChunks.entrySet().removeIf(entry -> {
         ChunkPos pos = entry.getKey();
         ChunkLoader.ChunkEntry chunkEntry = entry.getValue();
         if (currentTime >= chunkEntry.expirationTime) {
            this.serverLevel.m_7726_().removeRegionTicket(CHUNK_LOAD_TICKET, pos, chunkEntry.range, chunkEntry.holderId, false);
            return true;
         } else {
            return false;
         }
      });
   }

   public int getLoadedChunkCount() {
      return this.forcedChunks.size();
   }

   public void unloadAllChunks() {
      this.forcedChunks.forEach((pos, entry) -> this.serverLevel.m_7726_().removeRegionTicket(CHUNK_LOAD_TICKET, pos, entry.range, entry.holderId, false));
      this.forcedChunks.clear();
   }

   public void onWorldUnload() {
      this.unloadAllChunks();
      managers.remove(this.serverLevel.m_46472_());
   }

   public static ChunkPos[] calculateChunkPath(double startX, double startZ, double endX, double endZ) {
      int startChunkX = (int)Math.floor(startX / 16.0);
      int startChunkZ = (int)Math.floor(startZ / 16.0);
      int endChunkX = (int)Math.floor(endX / 16.0);
      int endChunkZ = (int)Math.floor(endZ / 16.0);
      List<ChunkPos> chunks = new ArrayList<>();
      int dx = Math.abs(endChunkX - startChunkX);
      int dz = Math.abs(endChunkZ - startChunkZ);
      int sx = startChunkX < endChunkX ? 1 : -1;
      int sz = startChunkZ < endChunkZ ? 1 : -1;
      int err = dx - dz;
      int currentX = startChunkX;
      int currentZ = startChunkZ;
      chunks.add(new ChunkPos(startChunkX, startChunkZ));

      for (; currentX != endChunkX || currentZ != endChunkZ; chunks.add(new ChunkPos(currentX, currentZ))) {
         int e2 = 2 * err;
         if (e2 > -dz) {
            err -= dz;
            currentX += sx;
         }

         if (e2 < dx) {
            err += dx;
            currentZ += sz;
         }
      }

      return chunks.toArray(new ChunkPos[0]);
   }

   private static class ChunkEntry {
      final long holderId;
      long expirationTime;
      int range;

      ChunkEntry(long holderId, long expirationTime, int range) {
         this.holderId = holderId;
         this.expirationTime = expirationTime;
         this.range = range;
      }
   }
}
