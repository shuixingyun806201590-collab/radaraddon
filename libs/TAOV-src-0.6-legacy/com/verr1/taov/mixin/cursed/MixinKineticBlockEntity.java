package com.verr1.taov.mixin.cursed;

import com.simibubi.create.content.kinetics.KineticNetwork;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({KineticBlockEntity.class})
public class MixinKineticBlockEntity {
   @Inject(
      method = {"getOrCreateNetwork"},
      at = {@At("RETURN")},
      cancellable = true,
      remap = false
   )
   void dontNullPointerException(CallbackInfoReturnable<KineticNetwork> cir) {
      if (cir.getReturnValue() == null) {
         cir.setReturnValue(new KineticNetwork());
      }
   }
}
