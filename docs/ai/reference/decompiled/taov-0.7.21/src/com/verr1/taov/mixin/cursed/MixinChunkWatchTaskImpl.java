package com.verr1.taov.mixin.cursed;

import com.verr1.taov.mixinduck.IBDuck;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.core.apigame.world.chunks.ChunkUnwatchTask;
import org.valkyrienskies.core.impl.chunk_tracking.b;

@Mixin({b.class})
public class MixinChunkWatchTaskImpl implements IBDuck {
   @Shadow(
      remap = false
   )
   @Final
   private double e;
   @Shadow(
      remap = false
   )
   @Final
   private long a;

   @Inject(
      method = {"a"},
      at = {@At("HEAD")},
      remap = false,
      cancellable = true
   )
   void fixChunkTracking(ChunkUnwatchTask other0, CallbackInfoReturnable<Integer> cir) {
      if (other0 != null) {
         IBDuck duck = (IBDuck)other0;
         int res = Double.compare(this.e, duck.taovmod$distanceToClosestPlayer());
         if (res == 0) {
            res = Long.compare(this.a, duck.taovmod$chunkPos());
         }

         cir.setReturnValue(res);
         cir.cancel();
      }
   }

   @Override
   public double taovmod$distanceToClosestPlayer() {
      return this.e;
   }

   @Override
   public long taovmod$chunkPos() {
      return this.a;
   }
}
