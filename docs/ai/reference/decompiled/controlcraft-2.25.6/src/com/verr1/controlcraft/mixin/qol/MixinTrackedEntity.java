package com.verr1.controlcraft.mixin.qol;

import com.verr1.controlcraft.hooks.NoCullEntityHooks;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkMap.TrackedEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.impl.config.VSCoreConfig;

@Mixin({TrackedEntity.class})
public class MixinTrackedEntity {
   @Mutable
   @Final
   @Shadow
   private int f_140473_;
   @Unique
   private boolean controlCraft$shouldNoCull;

   @Inject(
      method = {"<init>"},
      at = {@At("TAIL")}
   )
   private void adjustTrackingRangeForContraption(ChunkMap map, Entity entity, int range, int updateInterval, boolean trackDeltas, CallbackInfo ci) {
      if (NoCullEntityHooks.shouldNoCull(entity)) {
         this.controlCraft$shouldNoCull = true;
         this.f_140473_ = controlCraft$getDynamicTargetRange();
      }
   }

   @Redirect(
      method = {"updatePlayer"},
      at = @At(
         value = "INVOKE",
         target = "Ljava/lang/Math;min(II)I"
      )
   )
   private int overrideMinForContraption(int eff, int viewRange) {
      return this.controlCraft$shouldNoCull ? Math.max(eff, viewRange) : Math.min(eff, viewRange);
   }

   @Unique
   private static int controlCraft$getDynamicTargetRange() {
      return (int)VSCoreConfig.SERVER.getShipUnloadDistance() + 16;
   }
}
