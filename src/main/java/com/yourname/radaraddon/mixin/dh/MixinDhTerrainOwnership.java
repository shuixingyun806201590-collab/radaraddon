package com.yourname.radaraddon.mixin.dh;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional, version-specific exits; no hard references to DH or the mod implementation. */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.render.renderer.LodRenderer", remap = false)
abstract class MixinDhTerrainOwnership {
    @Unique private static MethodHandle radaraddon$captureOwnership;
    @Unique private static boolean radaraddon$ownershipFailed;

    // DH 3.2.0b: selected buffers have been handed to the terrain renderer.
    @Inject(method = "renderTerrain(Lcom/seibel/distanthorizons/core/wrapperInterfaces/render/renderPass/IDhTerrainRenderer;Lcom/seibel/distanthorizons/core/render/RenderBufferHandler;Lcom/seibel/distanthorizons/core/render/RenderParams;ZLcom/seibel/distanthorizons/core/wrapperInterfaces/minecraft/IProfilerWrapper;)V",
            at = @At("RETURN"), require = 0, remap = false)
    private void radaraddon$afterTerrain(@Coerce Object terrainRenderer, @Coerce Object handler,
            @Coerce Object params, boolean opaque, @Coerce Object profiler, CallbackInfo ci) {
        if (opaque) radaraddon$collectOwnership(handler, params);
    }

    // DH 2.4.5b: the renderer owns its GL draw loop directly.
    @Inject(method = "renderLodPass(Lcom/seibel/distanthorizons/api/interfaces/override/rendering/IDhApiShaderProgram;Lcom/seibel/distanthorizons/core/render/RenderBufferHandler;Lcom/seibel/distanthorizons/core/render/renderer/RenderParams;Z)V",
            at = @At("RETURN"), require = 0, remap = false)
    private void radaraddon$afterLegacyTerrain(@Coerce Object shader, @Coerce Object handler,
            @Coerce Object params, boolean opaque, CallbackInfo ci) {
        if (opaque) radaraddon$collectOwnership(handler, params);
    }

    @Unique
    private static void radaraddon$collectOwnership(Object handler, Object params) {
        if (radaraddon$ownershipFailed) return;
        try {
            if (radaraddon$captureOwnership == null) {
                Class<?> bridge = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundDhCoverage");
                radaraddon$captureOwnership = MethodHandles.lookup().findStatic(bridge, "capture",
                        MethodType.methodType(void.class, Object.class, Object.class));
            }
            radaraddon$captureOwnership.invokeExact(handler, params);
        } catch (Throwable ex) {
            if (ex instanceof Error error && !(error instanceof LinkageError)) throw error;
            radaraddon$ownershipFailed = true;
            System.err.println("[RadarAddon] DH terrain ownership bridge unavailable: " + ex);
            ex.printStackTrace(System.err);
        }
    }
}
