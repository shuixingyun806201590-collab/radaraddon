package com.verr1.taov.mixin.debug;

import com.llamalad7.mixinextras.sugar.Local;
import com.verr1.taov.Config;
import com.verr1.taov.mixinduck.IChunkMapDuck;
import com.verr1.taov.mixinduck.IServerChunkCacheDuck;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner.SpawnState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

@Mixin({ServerChunkCache.class})
public class MixinServerChunkCache implements IServerChunkCacheDuck {
   @Shadow
   @Final
   public ChunkMap f_8325_;
   @Shadow
   @Final
   public ServerLevel f_8329_;
   @Unique
   private ArrayDeque<Integer> taovMod$latestChunkCountQueue = new ArrayDeque<>(21);
   @Unique
   private long taovmod$iteratedShipChunkCounter = 0L;
   @Unique
   private long taovmod$tickChunkCounter = 0L;
   @Unique
   private long taovmod$tickShipChunkCounter = 0L;
   @Unique
   private long lastest$iteratedShipChunkCount = 0L;
   @Unique
   private long lastest$tickChunkCount = 0L;
   @Unique
   private long lastest$tickShipChunkCount = 0L;

   @Inject(
      method = {"tickChunks"},
      at = {@At(
         value = "INVOKE",
         target = "Ljava/util/Collections;shuffle(Ljava/util/List;)V"
      )},
      locals = LocalCapture.CAPTURE_FAILSOFT
   )
   void monitorChunksCount(
      CallbackInfo ci,
      long i,
      long j,
      boolean flag,
      LevelData leveldata,
      ProfilerFiller profilerfiller,
      int k,
      boolean flag1,
      int l,
      SpawnState naturalspawner$spawnstate,
      List list,
      boolean flag2
   ) {
      if (Config.ENABLE_CHUNK_TRACK_DEBUG) {
         this.taovmod$tickChunkCounter = 0L;
         this.taovmod$tickShipChunkCounter = 0L;
         this.taovmod$iteratedShipChunkCounter = 0L;
         if (this.taovMod$latestChunkCountQueue.size() >= 20) {
            this.taovMod$latestChunkCountQueue.removeFirst();
         }

         this.taovMod$latestChunkCountQueue.addLast(list.size());
      }
   }

   @Inject(
      method = {"tickChunks"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/level/chunk/LevelChunk;getPos()Lnet/minecraft/world/level/ChunkPos;"
      )}
   )
   void accumulateIteratedShipChunkCount(CallbackInfo ci, @Local LevelChunk chunk) {
      if (Config.ENABLE_CHUNK_TRACK_DEBUG) {
         boolean shipChunk = TaovMinecraftUtils.isChunkInShipyard(chunk.m_7697_().m_45588_(), this.f_8329_);
         if (shipChunk) {
            this.taovmod$iteratedShipChunkCounter++;
         }
      }
   }

   @Inject(
      method = {"tickChunks"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/server/level/ServerLevel;tickChunk(Lnet/minecraft/world/level/chunk/LevelChunk;I)V"
      )}
   )
   void accumulateChunkCount(CallbackInfo ci, @Local ChunkPos chunkpos) {
      if (Config.ENABLE_CHUNK_TRACK_DEBUG) {
         boolean shipChunk = TaovMinecraftUtils.isChunkInShipyard(chunkpos.m_45588_(), this.f_8329_);
         if (shipChunk) {
            this.taovmod$tickShipChunkCounter++;
         }

         this.taovmod$tickChunkCounter++;
      }
   }

   @Inject(
      method = {"tickChunks"},
      at = {@At("TAIL")}
   )
   void finalizeChunkCount(CallbackInfo ci) {
      if (Config.ENABLE_CHUNK_TRACK_DEBUG) {
         this.lastest$tickChunkCount = this.taovmod$tickChunkCounter;
         this.lastest$iteratedShipChunkCount = this.taovmod$iteratedShipChunkCounter;
         this.lastest$tickShipChunkCount = this.taovmod$tickShipChunkCounter;
      }
   }

   @Override
   public long taovMod$latestChunkCount() {
      if (!Config.ENABLE_CHUNK_TRACK_DEBUG) {
         return 0L;
      } else {
         return !this.taovMod$latestChunkCountQueue.isEmpty() ? (long)this.taovMod$latestChunkCountQueue.getFirst().intValue() : -1L;
      }
   }

   @Override
   public long taovMod$countShipYardChunk() {
      if (!Config.ENABLE_CHUNK_TRACK_DEBUG) {
         return 0L;
      } else {
         return this.f_8325_ instanceof IChunkMapDuck duck
            ? duck.taovmod$getChunkHoldersMap().keySet().longStream().filter(l -> TaovMinecraftUtils.isChunkInShipyard(l, this.f_8329_)).count()
            : -1L;
      }
   }

   @Override
   public long taovMod$tickChunkCount() {
      return this.lastest$tickChunkCount;
   }

   @Override
   public long taovMod$tickShipChunkCount() {
      return this.lastest$tickShipChunkCount;
   }

   @Override
   public long taovMod$iteratedShipChunkCount() {
      return this.lastest$iteratedShipChunkCount;
   }
}
