package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.foundation.camera.CameraClientChunkCacheExtension;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientChunkCache.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData.BlockEntityTagOutput;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({ClientChunkCache.class})
public abstract class MixinClientChunkCache {
   @Shadow
   Storage f_104410_;
   @Shadow
   @Final
   ClientLevel f_104411_;

   private static boolean isValidChunk(@Nullable LevelChunk p_104439_, int x, int z) {
      if (p_104439_ == null) {
         return false;
      } else {
         ChunkPos chunkpos = p_104439_.m_7697_();
         return chunkpos.f_45578_ == x && chunkpos.f_45579_ == z;
      }
   }

   @Inject(
      method = {"replaceWithPacketData"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private void onReplaceWithPacketData(
      int x, int z, FriendlyByteBuf buffer, CompoundTag chunkTag, Consumer<BlockEntityTagOutput> tagOutputConsumer, CallbackInfoReturnable<LevelChunk> cir
   ) {
      int renderDistance = (Integer)Minecraft.m_91087_().f_91066_.m_231984_().m_231551_();
      ChunkPos pos = new ChunkPos(x, z);
      boolean isInPlayerRange = this.f_104410_.m_104500_(x, z);
      if (!isInPlayerRange) {
         boolean shouldAddChunk = BlockPropertyConfig._ALWAYS_ADD_CAMERA_CHUNK;
         Vec3 cameraPos = ClientCameraManager.getLinkOrQueryCameraWorldPosition();
         if (cameraPos == null) {
            return;
         }

         ChunkPos cPos = new ChunkPos(BlockPos.m_274446_(cameraPos));
         if (ChunkMap.m_200878_(pos.f_45578_, pos.f_45579_, cPos.f_45578_, cPos.f_45579_, 2 * renderDistance + 1)) {
            shouldAddChunk = true;
         } else {
            ControlCraft.LOGGER.debug("Chunk: {} {} Not In View Range: cam: {}", new Object[]{x, z, new ChunkPos(BlockPos.m_274446_(cameraPos))});
         }

         if (shouldAddChunk) {
            LevelChunk newChunk = CameraClientChunkCacheExtension.replaceWithPacketData(
               this.f_104411_, x, z, new FriendlyByteBuf(buffer.copy()), chunkTag, tagOutputConsumer
            );
            cir.setReturnValue(newChunk);
         }
      }
   }

   @Inject(
      method = {"drop"},
      at = {@At("HEAD")}
   )
   private void drop(int x, int z, CallbackInfo ci) {
      ChunkPos pos = new ChunkPos(x, z);
      int renderDistance = (Integer)Minecraft.m_91087_().f_91066_.m_231984_().m_231551_();
      Vec3 cameraPos = ClientCameraManager.getLinkOrQueryCameraWorldPosition();
      if (cameraPos != null) {
         CameraClientChunkCacheExtension.drop(this.f_104411_, pos);
      }
   }

   @Inject(
      method = {"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;"},
      at = {@At("TAIL")},
      cancellable = true
   )
   private void getChunk(int x, int z, ChunkStatus requiredStatus, boolean requireChunk, CallbackInfoReturnable<LevelChunk> cir) {
      if (this.f_104410_.m_104500_(x, z)) {
         LevelChunk levelchunk = this.f_104410_.m_104479_(this.f_104410_.m_104481_(x, z));
         if (isValidChunk(levelchunk, x, z)) {
            return;
         }
      }

      LevelChunk chunk = CameraClientChunkCacheExtension.getChunk(x, z);
      if (chunk != null) {
         cir.setReturnValue(chunk);
      }
   }
}
