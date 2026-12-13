package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.perf.RenderPacing;
import com.yourname.radaraddon.client.perf.AtlasBudget;
import com.yourname.radaraddon.client.perf.FrameCostLog;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.world.FlightFramePressure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.renderer.texture.SpriteContents$InterpolationData", remap = false)
public abstract class MixinSpriteInterpolation {
    // Keep the ticker and original keyframes. Only omit optional in-between pixel synthesis.
    @Inject(method = {"uploadInterpolatedFrame", "m_245152_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$interpolation(CallbackInfo ci) {
        if (FlightFramePressure.local() >= 2 || RenderPacing.stressed() || AtlasBudget.exhausted()) {
            FrameCostLog.skippedInterpolation();
            CombatPerfProbe.count(CombatPerfProbe.SPRITE_DEFER);
            ci.cancel();
        }
    }
}
