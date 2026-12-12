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
