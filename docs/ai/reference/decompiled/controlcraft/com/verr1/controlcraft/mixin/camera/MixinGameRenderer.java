/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.llamalad7.mixinextras.injector.wrapoperation.Operation
 *  com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation
 *  com.mojang.blaze3d.systems.RenderSystem
 *  com.mojang.blaze3d.vertex.PoseStack
 *  net.minecraft.client.Camera
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.renderer.GameRenderer
 *  net.minecraft.client.renderer.LevelRenderer
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.BlockGetter
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Matrix3f
 *  org.joml.Matrix3fc
 *  org.joml.Matrix4f
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Quaternionf
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.spongepowered.asm.mixin.Final
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Shadow
 *  org.spongepowered.asm.mixin.injection.At
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 *  org.valkyrienskies.core.impl.game.ships.ShipTransformImpl
 */
package com.verr1.controlcraft.mixin.camera;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.mixinducks.ICameraDuck;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;

@Mixin(value={GameRenderer.class})
abstract class MixinGameRenderer {
    @Shadow
    @Final
    private Minecraft f_109059_;
    @Shadow
    @Final
    private Camera f_109054_;

    MixinGameRenderer() {
    }

    @Shadow
    protected abstract double m_109141_(Camera var1, float var2, boolean var3);

    @Shadow
    public abstract Matrix4f m_253088_(double var1);

    @WrapOperation(method={"renderLevel"}, at={@At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;prepareCullFrustum(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Matrix4f;)V")})
    private void setupCameraWithMountedShip(LevelRenderer instance, PoseStack ignore, Vec3 vec3, Matrix4f matrix4f, Operation<Void> prepareCullFrustum, float partialTicks, long finishTimeNano, PoseStack matrixStack) {
        if (this.f_109059_.f_91073_ == null) {
            prepareCullFrustum.call(new Object[]{instance, matrixStack, vec3, matrix4f});
            return;
        }
        CameraBlockEntity linkedCamera = ClientCameraManager.getLinkedCamera();
        if (linkedCamera == null) {
            prepareCullFrustum.call(new Object[]{instance, matrixStack, vec3, matrix4f});
            return;
        }
        ClientShip cameraClientShip = linkedCamera.getClientShip();
        Vector3d cameraPosOnShip = linkedCamera.getCameraPositionShip();
        if (this.f_109059_.f_91074_ == null) {
            prepareCullFrustum.call(new Object[]{instance, matrixStack, vec3, matrix4f});
            return;
        }
        boolean transformRotation = linkedCamera.transformRotation();
        boolean third = linkedCamera.thirdPerson();
        ((ICameraDuck)this.f_109054_).controlCraft$setupWithShipMounted((BlockGetter)this.f_109059_.f_91073_, (Entity)(this.f_109059_.m_91288_() == null ? this.f_109059_.f_91074_ : this.f_109059_.m_91288_()), third, false, partialTicks, cameraClientShip, (Vector3dc)cameraPosOnShip, transformRotation);
        ShipTransform renderTransform = Optional.ofNullable(cameraClientShip).map(ClientShip::getRenderTransform).orElse((ShipTransform)new ShipTransformImpl((Vector3dc)new Vector3d(), (Vector3dc)new Vector3d(), (Quaterniondc)new Quaterniond(), (Vector3dc)new Vector3d(1.0, 1.0, 1.0)));
        Quaternionf invShipRenderRotation = new Quaternionf((Quaterniondc)renderTransform.getShipToWorldRotation().conjugate(new Quaterniond()));
        matrixStack.m_252781_(transformRotation ? invShipRenderRotation : new Quaternionf());
        Matrix3f matrix3f = new Matrix3f((Matrix3fc)matrixStack.m_85850_().m_252943_());
        matrix3f.invert();
        RenderSystem.setInverseViewRotationMatrix((Matrix3f)matrix3f);
        double fov = this.m_109141_(this.f_109054_, partialTicks, true);
        prepareCullFrustum.call(new Object[]{instance, matrixStack, this.f_109054_.m_90583_(), this.m_253088_(Math.max(fov, (double)((Integer)this.f_109059_.f_91066_.m_231837_().m_231551_()).intValue()))});
    }
}

