package com.yourname.radaraddon.mixin.client;
import com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** The replacement owns clouds only after successful initialization on this frame. */
@Mixin(LevelRenderer.class)
public abstract class MixinCumulusVanillaClouds {
    @Inject(method = {"renderClouds(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V", "m_253054_(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void radaraddon$cumulusClouds(CallbackInfo ci) {
        if (!com.yourname.radaraddon.dhground.DhGroundConfig.cloudsEnabled() || CumulusRenderer.active()) ci.cancel();
    }
}
