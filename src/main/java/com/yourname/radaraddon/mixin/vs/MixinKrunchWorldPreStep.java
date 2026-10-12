package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.PhysicsIslandTelemetry;
import com.yourname.radaraddon.vs2.PhysicsThreadBooster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * World.preStep：原生分岛 + 返回 island 列表；计时分岛开销并记录岛数量。
 */
@Mixin(targets = "org.valkyrienskies.physics_api_krunch.KrunchNativePhysicsWorldReference", remap = false)
public abstract class MixinKrunchWorldPreStep {

    @Inject(method = "preStep", at = @At("HEAD"), remap = false)
    private void radar$worldPreHead(CallbackInfoReturnable<?> cir) {
        PhysicsThreadBooster.applyToCurrentThread();
        PhysicsIslandTelemetry.beginWorldPreStep();
    }

    @Inject(method = "preStep", at = @At("RETURN"), remap = false)
    private void radar$worldPreRet(CallbackInfoReturnable<?> cir) {
        PhysicsIslandTelemetry.endWorldPreStep(cir.getReturnValue());
    }
}
