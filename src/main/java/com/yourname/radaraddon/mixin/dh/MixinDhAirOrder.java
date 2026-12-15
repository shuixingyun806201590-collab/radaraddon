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

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.LodQuadTree", remap = false)
abstract class MixinDhAirOrder {
    @Unique private static volatile MethodHandle radaraddon$airHook;
    @Unique private static volatile boolean radaraddon$airUnavailable;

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
