package com.yourname.radaraddon.mixin.xaero;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "xaero.map.graphics.TextureUploader", remap = false)
abstract class MixinXaeroTextureUploader {
    @Unique private MethodHandle radaraddon$benchmarkGetter, radaraddon$benchmarkReady;
    @Unique private boolean radaraddon$skipSync, radaraddon$broken;

    @Inject(method = "uploadTextures()V", at = @At("HEAD"), require = 1, allow = 1)
    private void radaraddon$prepare(CallbackInfo ci) {
        radaraddon$skipSync = false;
        if (radaraddon$broken) return;
        try {
            if (radaraddon$benchmarkGetter == null) {
                MethodHandles.Lookup lookup = MethodHandles.lookup();
                Class<?> self = lookup.lookupClass();
                Class<?> benchmark = self.getDeclaredField("textureUploadBenchmark").getType();
                radaraddon$benchmarkGetter = lookup.findGetter(self, "textureUploadBenchmark", benchmark)
                        .asType(MethodType.methodType(Object.class, Object.class));
                radaraddon$benchmarkReady = lookup.findVirtual(benchmark, "radaraddon$asyncUploadReady",
                        MethodType.methodType(boolean.class)).asType(MethodType.methodType(boolean.class, Object.class));
            }
            Object benchmark = (Object) radaraddon$benchmarkGetter.invokeExact((Object) this);
            radaraddon$skipSync = (boolean) radaraddon$benchmarkReady.invokeExact(benchmark);
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            if (error instanceof ThreadDeath fatal) throw fatal;
            radaraddon$broken = true;
            System.err.println("[RadarAddon] Xaero upload bridge fallback: " + error);
        }
    }

    @Redirect(method = "uploadTextures()V", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glFinish()V"), require = 1, allow = 1)
    private void radaraddon$presampleSync() {
        if (!radaraddon$skipSync) GL11.glFinish();
    }
}
