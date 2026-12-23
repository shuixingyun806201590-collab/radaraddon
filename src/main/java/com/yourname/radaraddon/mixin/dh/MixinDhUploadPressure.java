package com.yourname.radaraddon.mixin.dh;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Class-digest gated DH 2.4.5b. Change only the admission comparison. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.LodRenderSection", remap = false)
abstract class MixinDhUploadPressure {
    @Shadow @Final private AtomicInteger uploadTaskCountRef;
    @Shadow public abstract boolean canRender();

    @Unique private static volatile MethodHandle radar88$uploadThreshold;
    @Unique private static volatile boolean radar88$uploadUnavailable;

    @ModifyExpressionValue(method = "uploadRenderDataToGpuAsync()Z", require = 0, remap = false,
            at = @At(value = "INVOKE", target =
                    "Lcom/seibel/distanthorizons/core/util/threading/PriorityTaskPicker$Executor;getPoolSize()I"))
    private int radar88$uploadLimit(int original) {
        if (radar88$uploadUnavailable) return original;
        try {
            MethodHandle bridge = radar88$uploadThreshold;
            if (bridge == null) {
                Object mod = ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                Class<?> policy = Class.forName("com.yourname.radaraddon.client.perf.DhUploadPressure",
                        true, mod.getClass().getClassLoader());
                bridge = MethodHandles.publicLookup().findStatic(policy, "threshold",
                        MethodType.methodType(int.class, int.class, AtomicInteger.class, boolean.class));
                radar88$uploadThreshold = bridge;
            }
            return (int) bridge.invokeExact(original, uploadTaskCountRef, canRender());
        } catch (Throwable failure) {
            if (failure instanceof VirtualMachineError fatal) throw fatal;
            if (failure instanceof ThreadDeath death) throw death;
            // A failed optional link must not leak DH's incremented admission ticket.
            radar88$uploadUnavailable = true;
            System.err.println("[RadarAddon] DH upload pacing unavailable, retaining DH limits. " + failure);
            return original;
        }
    }
}
