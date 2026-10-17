package com.yourname.radaraddon.mixin.vs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * VS {@code TickableCoroutineDispatcher.tick} 用 {@code removeAll} 跑队列；
 * 一条任务抛错会中止本 tick 剩余删除/同步。隔离单任务失败。
 */
@Mixin(
        targets = "org.valkyrienskies.core.impl.util.coroutines.TickableCoroutineDispatcher$tick$1",
        remap = false
)
public abstract class MixinTickableCoroutineSafe {

    @Inject(
            method = "invoke(Ljava/lang/Runnable;)Ljava/lang/Boolean;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radar$safeTickTask(Runnable task, CallbackInfoReturnable<Boolean> cir) {
        try {
            if (task != null) {
                task.run();
            }
        } catch (Throwable t) {
            System.err.println("[RadarAddon] VS tick task failed: " + t);
        }
        cir.setReturnValue(Boolean.TRUE);
    }
}
