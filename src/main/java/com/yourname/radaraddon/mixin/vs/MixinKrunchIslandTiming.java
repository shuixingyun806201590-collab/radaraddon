package com.yourname.radaraddon.mixin.vs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One island object per step. No lock, map or ThreadLocal on the parallel workers. */
@Mixin(targets = "org.valkyrienskies.physics_api_krunch.KrunchNativePhysicsWorldIsland", remap = false)
public abstract class MixinKrunchIslandTiming {
    @Unique private long radar$islandElapsedNs;

    @Inject(method = "preStep(Lorg/joml/Vector3dc;D)V", at = @At("HEAD"), require = 1, remap = false)
    private void radar$islandPre(CallbackInfo ci) {
        radar$islandElapsedNs = -System.nanoTime();
    }

    @Inject(method = "postStep()V", at = @At("RETURN"), require = 1, remap = false)
    private void radar$islandPost(CallbackInfo ci) {
        radar$islandElapsedNs += System.nanoTime();
    }
}
