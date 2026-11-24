package com.verr1.taov.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.taov.mixinduck.IPitchOrientedAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

@Pseudo
@Mixin({PitchOrientedContraptionEntity.class})
public abstract class MixinPitchOrientedContraptionEntity implements IPitchOrientedAccess {
   @Unique
   private float pivotDX = 0.0F;
   @Unique
   private float pivotDZ = 0.0F;

   @Override
   public void taov$setPivotOffset(float dx, float dz) {
      this.pivotDX = dx;
      this.pivotDZ = dz;
   }

   @Inject(
      method = {"applyLocalTransforms"},
      at = {@At("HEAD")},
      remap = false
   )
   private void taov$pivotBefore(PoseStack matrixStack, float partialTicks, CallbackInfo ci) {
      if (this.pivotDX != 0.0F || this.pivotDZ != 0.0F) {
         matrixStack.m_85837_((double)this.pivotDX, 0.0, (double)this.pivotDZ);
      }
   }

   @Inject(
      method = {"applyLocalTransforms"},
      at = {@At("RETURN")},
      remap = false
   )
   private void taov$pivotAfter(PoseStack matrixStack, float partialTicks, CallbackInfo ci) {
      if (this.pivotDX != 0.0F || this.pivotDZ != 0.0F) {
         matrixStack.m_85837_((double)(-this.pivotDX), 0.0, (double)(-this.pivotDZ));
      }
   }
}
