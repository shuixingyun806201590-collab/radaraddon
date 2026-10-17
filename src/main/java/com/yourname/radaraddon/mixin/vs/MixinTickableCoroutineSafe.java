package com.yourname.radaraddon.mixin.vs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * VS {@code TickableCoroutineDispatcher.tick} 用 {@code removeAll} 跑队列；
 * 原 {@code invoke} 就是 {@code task.run(); return true}。一条任务抛异常会中止本 tick
 * 剩余任务（留在队列下 tick 重跑同一条）。这里语义不变，只隔离单任务的 {@link Exception}；
 * {@link Error}（OOM、链接错误）照常抛出。日志限频，首条带堆栈。
 * 不硬引本模组类（VS 内织入），日志走 stderr。
 */
@Mixin(
        targets = "org.valkyrienskies.core.impl.util.coroutines.TickableCoroutineDispatcher$tick$1",
        remap = false
)
public abstract class MixinTickableCoroutineSafe {

    private static long radar$lastLogMs;
    private static int radar$suppressed;

    @Inject(
            method = "invoke(Ljava/lang/Runnable;)Ljava/lang/Boolean;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radar$safeTickTask(Runnable task, CallbackInfoReturnable<Boolean> cir) {
        try {
            task.run();
        } catch (Exception e) {
            long now = System.currentTimeMillis();
            if (radar$lastLogMs == 0L || now - radar$lastLogMs >= 10_000L) {
                System.err.println("[RadarAddon] VS tick task failed (suppressed " + radar$suppressed + " since last): " + e);
                if (radar$lastLogMs == 0L) e.printStackTrace();
                radar$lastLogMs = now;
                radar$suppressed = 0;
            } else {
                radar$suppressed++;
            }
        }
        cir.setReturnValue(Boolean.TRUE);
    }
}
