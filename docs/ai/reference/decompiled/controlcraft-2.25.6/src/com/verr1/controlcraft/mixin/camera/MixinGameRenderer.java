package com.verr1.controlcraft.mixin.camera;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.content.blocks.controlchair.ControlChairBlockEntity;
import com.verr1.controlcraft.foundation.input.MountedCameraOverride;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.foundation.managers.ClientControlChairManager;
import com.verr1.controlcraft.mixinducks.ICameraDuck;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;

@Mixin({GameRenderer.class})
abstract class MixinGameRenderer {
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
   private void setupCameraWithMountedShip(
      LevelRenderer instance,
      PoseStack ignore,
      Vec3 vec3,
      Matrix4f matrix4f,
      Operation<Void> prepareCullFrustum,
      float partialTicks,
      long finishTimeNano,
      PoseStack matrixStack
   ) {
      if (this.f_109059_.f_91073_ == null) {
         prepareCullFrustum.call(new Object[]{instance, matrixStack, vec3, matrix4f});
      } else {
         MountedCameraOverride mountedOverride = this.controlCraft$mountedOverride(partialTicks);
         if (mountedOverride == null) {
            prepareCullFrustum.call(new Object[]{instance, matrixStack, vec3, matrix4f});
         } else if (this.f_109059_.f_91074_ == null) {
            prepareCullFrustum.call(new Object[]{instance, matrixStack, vec3, matrix4f});
         } else {
            ((ICameraDuck)this.f_109054_)
               .controlCraft$setupWithShipMounted(
                  this.f_109059_.f_91073_,
                  (Entity)(this.f_109059_.m_91288_() == null ? this.f_109059_.f_91074_ : this.f_109059_.m_91288_()),
                  mountedOverride.thirdPerson(),
                  false,
                  partialTicks,
                  mountedOverride.clientShip(),
                  mountedOverride.positionInShip(),
                  mountedOverride.transformRotation()
               );
            ShipTransform renderTransform = Optional.ofNullable(mountedOverride.clientShip())
               .<ShipTransform>map(ClientShip::getRenderTransform)
               .orElse(new ShipTransformImpl(new Vector3d(), new Vector3d(), new Quaterniond(), new Vector3d(1.0, 1.0, 1.0)));
            Quaternionf invShipRenderRotation = new Quaternionf(renderTransform.getShipToWorldRotation().conjugate(new Quaterniond()));
            matrixStack.m_252781_(mountedOverride.transformRotation() ? invShipRenderRotation : new Quaternionf());
            Matrix3f matrix3f = new Matrix3f(matrixStack.m_85850_().m_252943_());
            matrix3f.invert();
            RenderSystem.setInverseViewRotationMatrix(matrix3f);
            double fov = this.m_109141_(this.f_109054_, partialTicks, true);
            prepareCullFrustum.call(
               new Object[]{
                  instance,
                  matrixStack,
                  this.f_109054_.m_90583_(),
                  this.m_253088_(Math.max(fov, (double)((Integer)this.f_109059_.f_91066_.m_231837_().m_231551_()).intValue()))
               }
            );
         }
      }
   }

   @Unique
   @Nullable
   private MountedCameraOverride controlCraft$mountedOverride(float partialTicks) {
      CameraBlockEntity linkedCamera = ClientCameraManager.getLinkedCamera();
      if (linkedCamera != null) {
         return new MountedCameraOverride(
            linkedCamera.getClientShip(), linkedCamera.getCameraPositionShip(), linkedCamera.thirdPerson(), linkedCamera.transformRotation()
         );
      } else if (!ClientControlChairManager.shouldOverrideMountedCamera()) {
         return null;
      } else {
         ShipMountedToData mountedData = ClientControlChairManager.mountedData(partialTicks);
         if (mountedData == null) {
            return null;
         } else {
            CameraType cameraType = this.f_109059_.f_91066_.m_92176_();
            boolean thirdPerson = !cameraType.m_90612_();
            ControlChairBlockEntity chair = ClientControlChairManager.getActiveChairBlockEntity();
            ClientShip clientShip = mountedData.getShipMountedTo() instanceof ClientShip ship ? ship : null;
            Vector3dc cameraPositionInShip = new Vector3d(mountedData.getMountPosInShip());
            Entity cameraEntity = (Entity)(this.f_109059_.m_91288_() == null ? this.f_109059_.f_91074_ : this.f_109059_.m_91288_());
            if (cameraEntity != null) {
               cameraPositionInShip = new Vector3d(cameraPositionInShip).add(0.0, (double)cameraEntity.m_20192_(), 0.0);
            }

            return new MountedCameraOverride(clientShip, cameraPositionInShip, thirdPerson, chair != null && chair.transformRotation(thirdPerson));
         }
      }
   }
}
