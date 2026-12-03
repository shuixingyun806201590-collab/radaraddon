package com.yourname.radaraddon.mixin.xaero;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "xaero.map.graphics.TextureUploadBenchmark", remap = false)
abstract class MixinXaeroUploadBenchmark {
    @Shadow private long[] accumulators, results;
    @Shadow private int[] totals, nOfElements;
    @Shadow private boolean[] finished;
    @Shadow private int nOfFinished;
    @Shadow private boolean allFinished;
    @Unique private Object radaraddon$timer;
    @Unique private MethodHandle radaraddon$ready, radaraddon$pre, radaraddon$post;
    @Unique private boolean radaraddon$initialized, radaraddon$armed, radaraddon$broken;

    @Unique
    public boolean radaraddon$asyncUploadReady() {
        if (radaraddon$broken) return false;
        try {
            if (!radaraddon$initialized) {
                radaraddon$initialized = true;
                Class<?> bridge = Class.forName("com.yourname.radaraddon.client.perf.MapUploadTimer", true,
                        Thread.currentThread().getContextClassLoader());
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                MethodHandle create = lookup.findStatic(bridge, "create", MethodType.methodType(Object.class,
                        long[].class, long[].class, int[].class, int[].class, boolean[].class));
                radaraddon$ready = lookup.findStatic(bridge, "ready", MethodType.methodType(boolean.class, Object.class));
                radaraddon$pre = lookup.findStatic(bridge, "pre", MethodType.methodType(boolean.class, Object.class));
                radaraddon$post = lookup.findStatic(bridge, "post", MethodType.methodType(boolean.class, Object.class, int.class));
                radaraddon$timer = (Object) create.invokeExact(accumulators, results, totals, nOfElements, finished);
            }
            boolean ready = (boolean) radaraddon$ready.invokeExact(radaraddon$timer);
            // Harvesting only happens at uploadTextures HEAD. Original getters and finish() remain valid.
            nOfFinished = 0;
            for (boolean done : finished) if (done) nOfFinished++;
            allFinished = nOfFinished == finished.length;
            return ready;
        } catch (Throwable error) { radaraddon$bridgeFailed(error); return false; }
    }

    @Inject(method = "pre()V", at = @At("HEAD"), require = 1, allow = 1)
    private void radaraddon$start(CallbackInfo ci) {
        radaraddon$armed = false;
        if (radaraddon$broken || radaraddon$timer == null) return;
        try { radaraddon$armed = (boolean) radaraddon$pre.invokeExact(radaraddon$timer); }
        catch (Throwable error) { radaraddon$bridgeFailed(error); }
        // Keep Misc.timerPre: a failed post must still have a valid original CPU timer.
    }

    @Inject(method = "post(I)V", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private void radaraddon$end(int type, CallbackInfo ci) {
        if (!radaraddon$armed || radaraddon$broken) return;
        radaraddon$armed = false;
        try { if ((boolean) radaraddon$post.invokeExact(radaraddon$timer, type)) ci.cancel(); }
        catch (Throwable error) { radaraddon$bridgeFailed(error); }
    }

    @Unique
    private void radaraddon$bridgeFailed(Throwable error) {
        if (error instanceof VirtualMachineError fatal) throw fatal;
        if (error instanceof ThreadDeath fatal) throw fatal;
        if (!radaraddon$broken) System.err.println("[RadarAddon] Xaero benchmark bridge fallback: " + error);
        radaraddon$broken = true;
    }
}
