package com.verr1.taov.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.mixinducks.ICameraDuck;
import com.verr1.taov.blocks.forbes_aa.ForbesAAGunBlockEntity;
import com.verr1.taov.foundation.client.forbes_aa.ForbesAAGunClientHandler;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.ClientShip;

@Mixin(
   value = {GameRenderer.class},
   priority = 1100
)
public abstract class MixinForbesAAGameRenderer {
   @Shadow
   @Final
   private Minecraft f_109059_;
   @Shadow
   @Final
   private Camera f_109054_;

   @Shadow
   protected abstract double m_109141_(Camera var1, float var2, boolean var3);

   @Shadow
   public abstract Matrix4f m_253088_(double var1);

   @WrapOperation(
      method = {"renderLevel"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraft/client/renderer/LevelRenderer;prepareCullFrustum(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Matrix4f;)V"
      )}
   )
   private void taov$setupForbesAACamera(
      LevelRenderer levelRenderer,
      PoseStack ignoredPoseStack,
      Vec3 ignoredCameraPosition,
      Matrix4f ignoredProjection,
      Operation<Void> original,
      float partialTicks,
      long finishTimeNano,
      PoseStack renderPoseStack
   ) {
      if (this.f_109059_.f_91073_ != null && this.f_109059_.f_91074_ != null) {
         ForbesAAGunBlockEntity gun = ForbesAAGunClientHandler.controlledGunOrNull(this.f_109059_.f_91074_);
         if (gun == null) {
            original.call(new Object[]{levelRenderer, renderPoseStack, ignoredCameraPosition, ignoredProjection});
         } else {
            ForbesAAGunClientHandler.updateRenderAimFromPlayer(this.f_109059_.f_91074_, partialTicks);
            ClientShip clientShip = ForbesAAGunClientHandler.clientShip(gun);
            Vector3dc cameraPositionInShip = ForbesAAGunClientHandler.cameraPositionInShip(gun, partialTicks);
            Entity cameraEntity = (Entity)(this.f_109059_.m_91288_() == null ? this.f_109059_.f_91074_ : this.f_109059_.m_91288_());
            CameraType cameraType = this.f_109059_.f_91066_.m_92176_();
            boolean thirdPerson = !cameraType.m_90612_();
            ((ICameraDuck)this.f_109054_)
               .controlCraft$setupWithShipMounted(
                  this.f_109059_.f_91073_, cameraEntity, thirdPerson, cameraType.m_90613_(), partialTicks, clientShip, cameraPositionInShip, true
               );
            Quaternionf invShipRenderRotation = clientShip == null
               ? new Quaternionf()
               : new Quaternionf(clientShip.getRenderTransform().getShipToWorldRotation().conjugate(new Quaterniond()));
            renderPoseStack.m_252781_(invShipRenderRotation);
            Matrix3f inverseViewRotation = new Matrix3f(renderPoseStack.m_85850_().m_252943_());
            inverseViewRotation.invert();
            RenderSystem.setInverseViewRotationMatrix(inverseViewRotation);
            double fov = this.m_109141_(this.f_109054_, partialTicks, true);
            boolean previousSuppressVSCameraMount = ForbesAAGunClientHandler.pushSuppressVSCameraMountData();

            try {
               original.call(
                  new Object[]{
                     levelRenderer,
                     renderPoseStack,
                     this.f_109054_.m_90583_(),
                     this.m_253088_(Math.max(fov, (double)((Integer)this.f_109059_.f_91066_.m_231837_().m_231551_()).intValue()))
                  }
               );
            } finally {
               ForbesAAGunClientHandler.popSuppressVSCameraMountData(previousSuppressVSCameraMount);
            }
         }
      } else {
         original.call(new Object[]{levelRenderer, renderPoseStack, ignoredCameraPosition, ignoredProjection});
      }
   }
}
