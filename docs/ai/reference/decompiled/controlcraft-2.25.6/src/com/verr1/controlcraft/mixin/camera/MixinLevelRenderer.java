package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({LevelRenderer.class})
public class MixinLevelRenderer {
   @Unique
   private Vec3 controlCraft$cachedPos = null;

   @ModifyVariable(
      method = {"setupRender"},
      at = @At("STORE"),
      ordinal = 0
   )
   private double modifyX(double x) {
      Player player = Minecraft.m_91087_().f_91074_;
      if (ClientCameraManager.isLinked() && player != null) {
         if (this.controlCraft$cachedPos == null) {
            this.controlCraft$cachedPos = Optional.ofNullable(ClientCameraManager.getLinkedCamera())
               .map(CameraBlockEntity::getCameraPosition)
               .map(ValkyrienSkies::toMinecraft)
               .orElse(player.m_20182_());
         }

         return this.controlCraft$cachedPos.f_82479_;
      } else {
         return x;
      }
   }

   @ModifyVariable(
      method = {"setupRender"},
      at = @At("STORE"),
      ordinal = 1
   )
   private double modifyY(double y) {
      Player player = Minecraft.m_91087_().f_91074_;
      if (ClientCameraManager.isLinked() && player != null) {
         if (this.controlCraft$cachedPos == null) {
            this.controlCraft$cachedPos = Optional.ofNullable(ClientCameraManager.getLinkedCamera())
               .map(CameraBlockEntity::getCameraPosition)
               .map(ValkyrienSkies::toMinecraft)
               .orElse(player.m_20182_());
         }

         return this.controlCraft$cachedPos.f_82480_;
      } else {
         return y;
      }
   }

   @ModifyVariable(
      method = {"setupRender"},
      at = @At("STORE"),
      ordinal = 2
   )
   private double modifyZ(double z) {
      Player player = Minecraft.m_91087_().f_91074_;
      if (ClientCameraManager.isLinked() && player != null) {
         if (this.controlCraft$cachedPos == null) {
            this.controlCraft$cachedPos = Optional.ofNullable(ClientCameraManager.getLinkedCamera())
               .map(CameraBlockEntity::getCameraPosition)
               .map(ValkyrienSkies::toMinecraft)
               .orElse(player.m_20182_());
         }

         return this.controlCraft$cachedPos.f_82481_;
      } else {
         return z;
      }
   }

   @Inject(
      method = {"setupRender"},
      at = {@At("RETURN")}
   )
   private void clearCache(Camera $, Frustum $$, boolean $$$, boolean $$$$, CallbackInfo ci) {
      this.controlCraft$cachedPos = null;
   }
}
