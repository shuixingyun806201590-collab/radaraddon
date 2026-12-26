package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.perf.WorldRenderWindow;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GameRenderer.class, remap=false, priority=1100)
abstract class MixinWorldRenderWindow {
    @Inject(method={"renderLevel","m_109089_"}, at=@At("HEAD"), require=1)
    private void radaraddon$prepare(CallbackInfo ci) { WorldRenderWindow.begin(); }

    @Inject(method={"renderLevel","m_109089_"}, require=0, at={
        @At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;prepareCullFrustum(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Matrix4f;)V"),
        @At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;m_253210_(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Matrix4f;)V")})
    private void radaraddon$beforeCull(CallbackInfo ci) { WorldRenderWindow.beforeCull(); }

    @Inject(method={"renderLevel","m_109089_"}, require=0, at={
        @At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;prepareCullFrustum(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Matrix4f;)V", shift=At.Shift.AFTER),
        @At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;m_253210_(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;Lorg/joml/Matrix4f;)V", shift=At.Shift.AFTER)})
    private void radaraddon$afterCull(CallbackInfo ci) { WorldRenderWindow.afterCull(); }

    @Inject(method={"renderLevel","m_109089_"}, require=0, at={
        @At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V"),
        @At(value="INVOKE", target="Lnet/minecraft/client/renderer/LevelRenderer;m_109599_(Lcom/mojang/blaze3d/vertex/PoseStack;FJZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;)V"),
        @At("RETURN")})
    private void radaraddon$world(CallbackInfo ci) { WorldRenderWindow.end(); }
}
