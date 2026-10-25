package com.verr1.taov.mixin.client;

import com.verr1.taov.foundation.client.forbes_aa.ForbesAAGunClientHandler;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;

@Mixin({VSGameUtilsKt.class})
public class MixinVSGameUtilsKt {
   @Inject(
      method = {"getShipMountedToData"},
      at = {@At("RETURN")},
      remap = false,
      cancellable = true
   )
   private static void controlCraft$getShipMountedToData(Entity passenger, Float partialTicks, CallbackInfoReturnable<ShipMountedToData> cir) {
      if (passenger instanceof LocalPlayer && passenger.m_9236_().f_46443_ && ForbesAAGunClientHandler.shouldSuppressVSCameraMountData()) {
         cir.setReturnValue(null);
      }
   }
}
