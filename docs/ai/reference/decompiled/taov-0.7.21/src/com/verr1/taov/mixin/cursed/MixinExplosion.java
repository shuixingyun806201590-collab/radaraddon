package com.verr1.taov.mixin.cursed;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({Explosion.class})
public class MixinExplosion {
   @Inject(
      method = {"getSeenPercent"},
      at = {@At("HEAD")},
      cancellable = true
   )
   private static void shut$Up$Mother$Fuckers$Stop$Causing$Sus$Clip$Log$Spam(Vec3 vec3, Entity entity, CallbackInfoReturnable<Float> cir) {
      if (entity instanceof SuperGlueEntity || entity instanceof AbstractContraptionEntity) {
         cir.setReturnValue(0.0F);
         cir.cancel();
      }
   }
}
