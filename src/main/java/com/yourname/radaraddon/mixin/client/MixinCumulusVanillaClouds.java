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
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void radaraddon$cumulusClouds(CallbackInfo ci) {
        if (CumulusRenderer.active()) ci.cancel();
    }
}
