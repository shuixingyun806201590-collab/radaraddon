package com.verr1.taov.mixin.cursed;

import com.verr1.taov.Config;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.NaturalSpawner.SpawnState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({NaturalSpawner.class})
public class MixinNaturalSpawner {
   @Inject(
      method = {"spawnForChunk"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void doNotSpawn(ServerLevel world, LevelChunk chunk, SpawnState state, boolean bl1, boolean bl2, boolean bl3, CallbackInfo ci) {
      if (Config.ENABLE_SPAWN_DISABLE) {
         ci.cancel();
      }
   }
}
