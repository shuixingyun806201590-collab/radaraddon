package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.perf.AtlasBudget;
import com.yourname.radaraddon.client.perf.FrameCostLog;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TextureAtlas.class, remap = false)
abstract class MixinTextureAtlasPacing {
    @Inject(method = {"cycleAnimationFrames", "m_118270_"}, at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$atlasBegin(CallbackInfo ci) {
        AtlasBudget.begin(System.nanoTime());
    }

    @Inject(method = {"cycleAnimationFrames", "m_118270_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$atlasEnd(CallbackInfo ci) {
        FrameCostLog.atlas(AtlasBudget.end(System.nanoTime()));
    }
}
