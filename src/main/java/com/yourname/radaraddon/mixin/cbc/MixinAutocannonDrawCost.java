package com.yourname.radaraddon.mixin.cbc;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonProjectileRenderer;

/** Count once in the concrete method, excluding the generic bridge. Keep CBC's shared COLOR/SHRAPNEL batches. */
@Mixin(value = AutocannonProjectileRenderer.class, remap = false)
abstract class MixinAutocannonDrawCost {
    @Unique private static final String RADAR_DRAW = "render(Lrbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
    @Unique private static MethodHandle radar$drawStart, radar$drawEnd;
    @Unique private static boolean radar$drawUnavailable;
    @Unique private long radar$drawStarted;

    @Inject(method = RADAR_DRAW, at = @At("HEAD"), remap = false, require = 0)
    private void radar$beginDraw(CallbackInfo ci) {
        if (radar$drawUnavailable) return;
        try {
            if (radar$drawStart == null) {
                Object mod = ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                Class<?> bridge = Class.forName("com.yourname.radaraddon.client.perf.CbcVisualWork", true,
                        mod.getClass().getClassLoader());
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                radar$drawEnd = lookup.findStatic(bridge, "endDraw", MethodType.methodType(void.class, long.class));
                radar$drawStart = lookup.findStatic(bridge, "start", MethodType.methodType(long.class));
            }
            radar$drawStarted = (long) radar$drawStart.invokeExact();
        } catch (Throwable ex) {
            radar$drawFallback(ex);
        }
    }

    @Inject(method = RADAR_DRAW, at = @At("RETURN"), remap = false, require = 0)
    private void radar$endDraw(CallbackInfo ci) {
        if (radar$drawStarted == 0 || radar$drawUnavailable) return;
        try {
            radar$drawEnd.invokeExact(radar$drawStarted);
        } catch (Throwable ex) {
            radar$drawFallback(ex);
        }
    }

    @Unique
    private static void radar$drawFallback(Throwable ex) {
        if (ex instanceof VirtualMachineError fatal) throw fatal;
        if (ex instanceof ThreadDeath death) throw death;
        radar$drawUnavailable = true;
        System.err.println("[RadarAddon] CBC draw timing unavailable. " + ex);
    }
}
