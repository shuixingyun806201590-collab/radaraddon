package com.yourname.radaraddon.mixin.xaero;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** MapLimiter 1.38.8 reports KiB and starts eviction below 204800.
 * Avoid a synchronous driver query per frame while far from the threshold. */
@Pseudo
@Mixin(targets="xaero.map.MapLimiter", remap=false)
abstract class MixinXaeroVram {
    @Shadow private int availableVRAM;
    @Unique private long radaraddon$lastQuery;

    @Inject(method="updateAvailableVRAM()V", at=@At("HEAD"), cancellable=true, require=1)
    private void radaraddon$vram(CallbackInfo ci) {
        long now = System.nanoTime(), elapsed = now - radaraddon$lastQuery;
        if (availableVRAM >= 524288 && radaraddon$lastQuery != 0
                && elapsed >= 0 && elapsed < 100_000_000L) {
            ci.cancel();
        } else radaraddon$lastQuery = now;
    }
}
