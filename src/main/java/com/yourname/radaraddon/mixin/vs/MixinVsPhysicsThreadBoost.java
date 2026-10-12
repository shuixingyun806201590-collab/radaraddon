package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.PhysicsThreadBooster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "org.valkyrienskies.core.impl.shadow.Ap", remap = false)
public abstract class MixinVsPhysicsThreadBoost {

    @Inject(method = "run()V", at = @At("HEAD"), remap = false, require = 0)
    private void radar$boostPhysThread(CallbackInfo ci) {
        PhysicsThreadBooster.applyToCurrentThread();
    }
}
