package com.yourname.radaraddon.mixin.dh;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Comparator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.LodQuadTree", remap = false)
abstract class MixinDhAirOrder {
    @Unique private static volatile MethodHandle radaraddon$airHook;
    @Unique private static volatile boolean radaraddon$airUnavailable;

    @Unique private static volatile MethodHandle radaraddon$edgeHook;

    @Inject(method = "reloadPos(J)V", at = @At("HEAD"), require = 1, remap = false)
    private void radaraddon$expireEdges(long pos, CallbackInfo callback) {
        if (radaraddon$airUnavailable) return;
        try {
            MethodHandle hook = radaraddon$edgeHook;
            if (hook == null) {
                Class<?> bridge = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundObjectAirBridge");
                hook = MethodHandles.publicLookup().findStatic(bridge, "invalidate",
                        MethodType.methodType(void.class, Object.class, long.class));
                radaraddon$edgeHook = hook;
            }
            hook.invokeExact((Object) this, pos);
        } catch (Throwable unavailable) {
            if (unavailable instanceof VirtualMachineError fatal) throw fatal;
            if (unavailable instanceof ThreadDeath death) throw death;
            radaraddon$airUnavailable = true;
            System.err.println("[RadarAddon] DH edge invalidation unavailable: " + unavailable);
        }
    }

    @ModifyArg(method = "loadQueuedSections", at = @At(value = "INVOKE",
            target = "Ljava/util/ArrayList;sort(Ljava/util/Comparator;)V"), index = 0, require = 1, remap = false)
    private Comparator<?> radaraddon$prioritize(Comparator<?> base) {
        if (radaraddon$airUnavailable) return base;
        try {
            MethodHandle hook = radaraddon$airHook;
            if (hook == null) {
                Class<?> bridge = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundObjectAirBridge");
                hook = MethodHandles.publicLookup().findStatic(bridge, "order",
                        MethodType.methodType(Comparator.class, Object.class, Comparator.class));
                radaraddon$airHook = hook;
            }
            return (Comparator<?>) hook.invokeExact((Object) this, base);
        } catch (Throwable unavailable) {
            if (unavailable instanceof VirtualMachineError fatal) throw fatal;
            if (unavailable instanceof ThreadDeath death) throw death;
            radaraddon$airUnavailable = true;
            System.err.println("[RadarAddon] MixinDhAirOrder unavailable: " + unavailable);
            return base;
        }
    }
}
