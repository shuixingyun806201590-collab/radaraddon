package com.verr1.taov.mixin.cursed;

import com.verr1.controlcraft.foundation.camera.CameraBoundFakePlayer;
import com.verr1.taov.unstable.blocks.AiBoundFakePlayer;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ChunkMap.class})
public class MixinChunkMap {
   @Inject(
      method = {"updateChunkTracking"},
      at = {@At("HEAD")},
      cancellable = true
   )
   void doNotSendUpdate(
      ServerPlayer player,
      ChunkPos p_183756_,
      MutableObject<ClientboundLevelChunkWithLightPacket> p_183757_,
      boolean p_183758_,
      boolean p_183759_,
      CallbackInfo ci
   ) {
      if (player instanceof CameraBoundFakePlayer || player instanceof AiBoundFakePlayer) {
         ci.cancel();
      }
   }
}
