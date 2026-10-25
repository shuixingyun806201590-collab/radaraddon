package com.verr1.controlcraft.foundation.camera;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData.BlockEntityTagOutput;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ChunkEvent.Load;
import net.minecraftforge.event.level.ChunkEvent.Unload;

public class CameraClientChunkCacheExtension {
   private static final Long2ObjectOpenHashMap<LevelChunk> CHUNK_MAP = new Long2ObjectOpenHashMap();
   private static final Long2ObjectOpenHashMap<LevelChunk> CHUNK_MAP_OTHER_THREADS = new Long2ObjectOpenHashMap();

   private CameraClientChunkCacheExtension() {
   }

   public static void drop(ClientLevel level, ChunkPos chunkPos) {
      if (Minecraft.m_91087_().m_18695_()) {
         long chunkPosLong = chunkPos.m_45588_();
         LevelChunk chunk = (LevelChunk)CHUNK_MAP.get(chunkPosLong);
         if (chunk != null) {
            modifyChunkMaps(map -> map.remove(chunkPosLong));
            MinecraftForge.EVENT_BUS.post(new Unload(chunk));
            level.m_104665_(chunk);
         }
      }
   }

   public static LevelChunk getChunk(int x, int z) {
      long chunkPos = ChunkPos.m_45589_(x, z);
      if (Minecraft.m_91087_().m_18695_()) {
         return (LevelChunk)CHUNK_MAP.get(chunkPos);
      } else {
         synchronized (CHUNK_MAP_OTHER_THREADS) {
            return (LevelChunk)CHUNK_MAP_OTHER_THREADS.get(chunkPos);
         }
      }
   }

   public static int size() {
      return CHUNK_MAP.size();
   }

   public static LevelChunk replaceWithPacketData(
      ClientLevel level, int x, int z, FriendlyByteBuf packetData, CompoundTag chunkTag, Consumer<BlockEntityTagOutput> tagOutput
   ) {
      if (!Minecraft.m_91087_().m_18695_()) {
         throw new UnsupportedOperationException("replaceWithPacketData called off-thread, this shouldn't happen!");
      } else {
         ChunkPos chunkPos = new ChunkPos(x, z);
         long longChunkPos = chunkPos.m_45588_();
         LevelChunk chunk = (LevelChunk)CHUNK_MAP.get(longChunkPos);
         if (chunk == null) {
            LevelChunk newChunk = new LevelChunk(level, chunkPos);
            chunk = newChunk;
            newChunk.m_187971_(packetData, chunkTag, tagOutput);
            modifyChunkMaps(map -> map.put(longChunkPos, newChunk));
         }

         level.m_171649_(chunkPos);
         MinecraftForge.EVENT_BUS.post(new Load(chunk, false));
         return chunk;
      }
   }

   private static void modifyChunkMaps(Consumer<Long2ObjectOpenHashMap<LevelChunk>> operation) {
      operation.accept(CHUNK_MAP);
      synchronized (CHUNK_MAP_OTHER_THREADS) {
         operation.accept(CHUNK_MAP_OTHER_THREADS);
      }
   }

   public static void clear() {
      CHUNK_MAP.clear();
      CHUNK_MAP_OTHER_THREADS.clear();
   }
}
