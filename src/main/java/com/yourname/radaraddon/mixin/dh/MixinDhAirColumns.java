package com.yourname.radaraddon.mixin.dh;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.CompletableFuture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.LodRenderSection", remap = false)
abstract class MixinDhAirColumns {
    @Unique private static volatile MethodHandle radaraddon$airHook;
    @Unique private static volatile boolean radaraddon$airUnavailable;

    @Inject(method = "getRenderSourceForPosAsync(JLcom/seibel/distanthorizons/core/enums/EDhDirection;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void radaraddon$full(long pos, @Coerce Object direction, CallbackInfoReturnable<CompletableFuture<?>> result) {
        radaraddon$columns(pos, direction, null, result);
    }

    @Inject(method = "getRenderSourceForPosAsync(JLcom/seibel/distanthorizons/core/enums/EDhDirection;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void radaraddon$partial(long pos, @Coerce Object direction, CallbackInfoReturnable<CompletableFuture<?>> result) {
        radaraddon$columns(pos, direction, result.getReturnValue(), result);
    }

    @Unique
    private void radaraddon$columns(long pos, Object direction, CompletableFuture<?> nativeLoad,
                                    CallbackInfoReturnable<CompletableFuture<?>> result) {
        if (radaraddon$airUnavailable) return;
        try {
            MethodHandle hook = radaraddon$airHook;
            if (hook == null) {
                Class<?> bridge = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundObjectAirBridge");
                hook = MethodHandles.publicLookup().findStatic(bridge, "supply",
                        MethodType.methodType(CompletableFuture.class, Object.class, long.class, Object.class, CompletableFuture.class));
                radaraddon$airHook = hook;
            }
            CompletableFuture<?> supplied = (CompletableFuture<?>) hook.invokeExact((Object) this, pos, direction, nativeLoad);
            if (supplied != null) result.setReturnValue(supplied);
        } catch (Throwable unavailable) {
            if (unavailable instanceof VirtualMachineError fatal) throw fatal;
            if (unavailable instanceof ThreadDeath death) throw death;
            radaraddon$airUnavailable = true;
            System.err.println("[RadarAddon] MixinDhAirColumns unavailable: " + unavailable);
        }
    }
}
