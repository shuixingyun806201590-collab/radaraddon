package com.verr1.taov.mixin.client;

import com.verr1.taov.foundation.client.forbes_aa.ForbesAAGunClientHandler;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({HumanoidModel.class})
public abstract class MixinForbesAASeatHumanoidPose<T extends LivingEntity> extends AgeableListModel<T> {
   @Shadow
   @Final
   public ModelPart f_102808_;
   @Shadow
   @Final
   public ModelPart f_102809_;
   @Shadow
   @Final
   public ModelPart f_102812_;
   @Shadow
   @Final
   public ModelPart f_102811_;
   @Shadow
   @Final
   public ModelPart f_102814_;
   @Shadow
   @Final
   public ModelPart f_102813_;

   @Inject(
      method = {"setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"},
      at = {@At("TAIL")}
   )
   private void taov$setupForbesAASeatPose(
      T livingEntity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci
   ) {
      Entity vehicle = livingEntity.m_20202_();
      if (ForbesAAGunClientHandler.isForbesSeat(vehicle)) {
         HumanoidModel<?> self = (HumanoidModel<?>)this;
         self.f_102808_.f_104203_ = 0.0F;
         self.f_102808_.f_104204_ = 0.0F;
         self.f_102809_.m_104315_(self.f_102808_);
         self.f_102812_.f_104203_ = -1.15F;
         self.f_102812_.f_104204_ = 0.32F;
         self.f_102812_.f_104205_ = 0.0F;
         self.f_102811_.f_104203_ = -1.15F;
         self.f_102811_.f_104204_ = -0.32F;
         self.f_102811_.f_104205_ = 0.0F;
         self.f_102814_.f_104203_ = -1.35F;
         self.f_102814_.f_104204_ = 0.25F;
         self.f_102813_.f_104203_ = -1.35F;
         self.f_102813_.f_104204_ = -0.25F;
      }
   }
}
