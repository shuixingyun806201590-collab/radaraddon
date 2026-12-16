package com.yourname.radaraddon.mixin.dh;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.ConcurrentLinkedQueue;
import org.spongepowered.asm.mixin.Final;

/** Keep the caller backtrace, materialize StackTraceElements only on a failed GL call. */
@Pseudo
@Mixin(targets="com.seibel.distanthorizons.core.render.glObject.GLProxy", remap=false)
abstract class MixinDhLazyGlTask {
    @Unique private static boolean radaraddon$loggedQueue;
    @Unique private static java.lang.invoke.MethodHandle radaraddon$glBudget;
    @Unique private static boolean radaraddon$glFallback;

    // The verified DH build checks this deadline AFTER running a task and BEFORE
    // polling again. Never cancel a task or replace DH's queue/error handling.
    @org.spongepowered.asm.mixin.injection.ModifyConstant(
            method = "runRenderThreadTasks()V", remap = false, require = 0,
            constant = @org.spongepowered.asm.mixin.injection.Constant(longValue = 4_000_000L))
    private static long radaraddon$glDeadline(long original) {
        if (radaraddon$glFallback) return original;
        try {
            if (radaraddon$glBudget == null) {
                Class<?> type = Class.forName("com.yourname.radaraddon.world.TerrainPacing");
                radaraddon$glBudget = java.lang.invoke.MethodHandles.publicLookup()
                        .findStatic(type, "dhQueueBudget", java.lang.invoke.MethodType.methodType(long.class));
            }
            return (long) radaraddon$glBudget.invokeExact();
        } catch (Throwable unavailable) {
            if (unavailable instanceof VirtualMachineError fatal) throw fatal;
            if (unavailable instanceof ThreadDeath death) throw death;
            radaraddon$glFallback = true;
            System.err.println("[RadarAddon] DH upload pacing unavailable: " + unavailable);
            return original;
        }
    }
    @Shadow @Final private static ConcurrentLinkedQueue<Runnable> RENDER_THREAD_RUNNABLE_QUEUE;
    @Shadow private static void runOpenGlCall(Runnable task, StackTraceElement[] origin) {
        throw new AssertionError();
    }

    @Inject(method="queueRunningOnRenderThread(Ljava/lang/Runnable;)V", at=@At("HEAD"),
            cancellable=true, require=1, remap=false)
    private static void radaraddon$queue(Runnable task, CallbackInfo ci) {
        Throwable origin = new Throwable();
        // Report activation from the consumer, never contend between producers.
        RENDER_THREAD_RUNNABLE_QUEUE.add(() -> {
            if (!radaraddon$loggedQueue) {
                radaraddon$loggedQueue = true;
                System.out.println("[RadarAddon] DH lazy queue executing");
            }
            try {
                task.run();
            } catch (Exception failure) {
                // DH owns reporting. Re-throw only the captured exception, never retry the task.
                runOpenGlCall(() -> radaraddon$raise(failure), origin.getStackTrace());
            }
        });
        ci.cancel();
    }

    @Unique @SuppressWarnings("unchecked")
    private static <T extends Throwable> void radaraddon$raise(Throwable failure) throws T {
        throw (T)failure;
    }
}
