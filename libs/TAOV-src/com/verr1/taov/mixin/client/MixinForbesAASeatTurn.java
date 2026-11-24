package com.verr1.taov.mixin.client;

import com.verr1.taov.foundation.client.forbes_aa.ForbesAAGunClientHandler;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Entity.class})
public abstract class MixinForbesAASeatTurn {
   @Unique
   private final Entity taov$self = (Entity)this;

   @Inject(
      method = {"turn"},
      at = {@At("TAIL")}
   )
   private void taov$turnForbesAAGun(double yaw, double pitch, CallbackInfo ci) {
      ForbesAAGunClientHandler.updateAimFromPlayer(this.taov$self);
   }
}
