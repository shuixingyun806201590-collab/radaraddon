package com.yourname.radaraddon.mixin.controlcraft;

import com.verr1.controlcraft.foundation.api.operatable.Executable;
import com.verr1.controlcraft.foundation.executor.Executor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * ControlCraft {@code Executor.tick} 里一条延迟任务抛错会带崩整个 server tick。
 * TAOV {@code clearItems}/{@code discard} 会在船消失后仍被 defer。隔离单任务失败。
 */
@Mixin(value = Executor.class, remap = false)
public abstract class MixinControlCraftExecutorSafeTick {

    @Redirect(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/verr1/controlcraft/foundation/api/operatable/Executable;run()V",
                    remap = false
            ),
            remap = false,
            require = 0
    )
    private void radar$safeRun(Executable executable) {
        try {
            if (executable != null) {
                executable.run();
            }
        } catch (Throwable t) {
            System.err.println("[RadarAddon] ControlCraft deferred task failed: " + t);
        }
    }
}
