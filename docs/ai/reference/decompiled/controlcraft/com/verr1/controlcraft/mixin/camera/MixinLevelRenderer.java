/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Camera
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.client.renderer.LevelRenderer
 *  net.minecraft.client.renderer.culling.Frustum
 *  net.minecraft.world.phys.Vec3
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Unique
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.ModifyVariable
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 */
package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={LevelRenderer.class})
public class MixinLevelRenderer {
    @Unique
    private Vec3 controlCraft$cachedPos = null;

    @ModifyVariable(method={"setupRender"}, at=@At(value="STORE"), ordinal=0)
    private double modifyX(double x) {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (!ClientCameraManager.isLinked() || player == null) {
            return x;
        }
        if (this.controlCraft$cachedPos == null) {
            this.controlCraft$cachedPos = Optional.ofNullable(ClientCameraManager.getLinkedCamera()).map(CameraBlockEntity::getCameraPosition).map(ValkyrienSkies::toMinecraft).orElse(player.m_20182_());
        }
        return this.controlCraft$cachedPos.f_82479_;
    }

    @ModifyVariable(method={"setupRender"}, at=@At(value="STORE"), ordinal=1)
    private double modifyY(double y) {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (!ClientCameraManager.isLinked() || player == null) {
            return y;
        }
        if (this.controlCraft$cachedPos == null) {
            this.controlCraft$cachedPos = Optional.ofNullable(ClientCameraManager.getLinkedCamera()).map(CameraBlockEntity::getCameraPosition).map(ValkyrienSkies::toMinecraft).orElse(player.m_20182_());
        }
        return this.controlCraft$cachedPos.f_82480_;
    }

    @ModifyVariable(method={"setupRender"}, at=@At(value="STORE"), ordinal=2)
    private double modifyZ(double z) {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (!ClientCameraManager.isLinked() || player == null) {
            return z;
        }
        if (this.controlCraft$cachedPos == null) {
            this.controlCraft$cachedPos = Optional.ofNullable(ClientCameraManager.getLinkedCamera()).map(CameraBlockEntity::getCameraPosition).map(ValkyrienSkies::toMinecraft).orElse(player.m_20182_());
        }
        return this.controlCraft$cachedPos.f_82481_;
    }

    @Inject(method={"setupRender"}, at={@At(value="RETURN")})
    private void clearCache(Camera $, Frustum $$, boolean $$$, boolean $$$$, CallbackInfo ci) {
        this.controlCraft$cachedPos = null;
    }
}

