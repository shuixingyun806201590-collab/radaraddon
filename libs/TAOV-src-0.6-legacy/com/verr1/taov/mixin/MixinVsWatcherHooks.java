package com.verr1.taov.mixin;

import com.verr1.controlcraft.hooks.VsChunkWatcherHook;
import com.verr1.taov.unstable.blocks.AiBoundFakePlayer;
import java.util.HashSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.apigame.world.IPlayer;

@Mixin({VsChunkWatcherHook.class})
public class MixinVsWatcherHooks {
   @Inject(
      method = {"addExtraWatchers"},
      at = {@At("HEAD")},
      remap = false
   )
   private static void addWatchers(HashSet<IPlayer> toAdd, CallbackInfo ci) {
      toAdd.addAll(AiBoundFakePlayer.getAllWatchers());
   }
}
