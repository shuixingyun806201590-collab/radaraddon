package com.yourname.radaraddon.mixin.dh;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Exact DH 2.4.5b queue only. The original completion callback restarts admission. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.generation.WorldGenerationQueue", remap = false)
abstract class MixinDhGenerationPressure {
    @Shadow(remap = false) @Final private ConcurrentHashMap<?, ?> inProgressGenTasksByLodPos;
    @Unique private static volatile MethodHandle radaraddon$generationBusy;
    @Unique private static volatile boolean radaraddon$noGenerationBridge;

    @Inject(method = "isGeneratorBusy()Z", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private void radaraddon$paceGeneration(CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() || radaraddon$noGenerationBridge) return;
        int active = inProgressGenTasksByLodPos.size();
        if (active == 0) return;
        try {
            MethodHandle check = radaraddon$generationBusy;
            if (check == null) {
                Class<?> type = Class.forName("com.yourname.radaraddon.client.perf.GenerationPressure");
                check = MethodHandles.publicLookup().findStatic(type, "busy", MethodType.methodType(boolean.class, int.class));
                radaraddon$generationBusy = check;
            }
            if ((boolean) check.invokeExact(active)) result.setReturnValue(true);
        } catch (Throwable unavailable) {
            if (unavailable instanceof VirtualMachineError fatal) throw fatal;
            if (unavailable instanceof ThreadDeath death) throw death;
            radaraddon$noGenerationBridge = true;
            System.err.println("[RadarAddon] DH queue pacing unavailable: " + unavailable);
        }
    }
}
