package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TAOV 质量过低自毁会 {@code executeLater(clearItems(aabb), 125)}。
 * {@code aabb()} 在船已删时为 null，或 125 tick 后变换已空，
 * {@code ValkyrienSkies.toMinecraft} 对 Kotlin 非空参数抛 NPE，EventBus 直接炸服。
 * 织进 taov 后禁止硬引用 radaraddon。
 */
@Mixin(value = AIManagerBlockEntity.class, remap = false)
public abstract class MixinAIManagerClearItems {

    @Inject(method = "clearItems", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void radar$safeClearItems(CallbackInfoReturnable<Runnable> cir) {
        Runnable inner = cir.getReturnValue();
        cir.setReturnValue(() -> {
            try {
                if (inner != null) {
                    inner.run();
                }
            } catch (Throwable t) {
                System.err.println("[RadarAddon] TAOV clearItems skipped (ship already gone): " + t);
            }
        });
    }
}
