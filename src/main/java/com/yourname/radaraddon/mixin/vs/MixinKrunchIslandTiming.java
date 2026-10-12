package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.PhysicsIslandTelemetry;
import com.yourname.radaraddon.vs2.PhysicsThreadBooster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Krunch 每岛步进外围计时（含 subStep 循环，直到 postStep）。
 */
@Mixin(targets = "org.valkyrienskies.physics_api_krunch.KrunchNativePhysicsWorldIsland", remap = false)
public abstract class MixinKrunchIslandTiming {

    @Inject(method = "preStep", at = @At("HEAD"), remap = false)
    private void radar$islandPre(CallbackInfo ci) {
        PhysicsThreadBooster.applyToCurrentThread();
        PhysicsIslandTelemetry.beginIsland(this);
    }

    @Inject(method = "postStep", at = @At("RETURN"), remap = false)
    private void radar$islandPost(CallbackInfo ci) {
        PhysicsIslandTelemetry.endIsland(this);
    }
}
