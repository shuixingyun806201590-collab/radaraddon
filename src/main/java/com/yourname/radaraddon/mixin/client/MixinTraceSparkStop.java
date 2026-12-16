package com.yourname.radaraddon.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="me.lucko.spark.common.command.modules.SamplerModule", remap=false)
abstract class MixinTraceSparkStop {
    @Inject(method="profilerStop", at=@At("HEAD"), require=0)
    private void radaraddon$traceStop(CallbackInfo ci) {
        try {
            Class.forName("com.yourname.radaraddon.client.perf.FlightTraceContext")
                    .getMethod("sparkStop").invoke(null);
        } catch (ReflectiveOperationException | LinkageError | SecurityException ignored) {
            // An unavailable optional marker must never interfere with profiler shutdown.
        }
    }
}
