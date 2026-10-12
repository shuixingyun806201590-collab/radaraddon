package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.PhysicsThreadBooster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * VS 物理线程入口：At 用 Kotlin ThreadsKt 启动名为 "Physics thread" 的线程，
 * 实际 Runnable 是 At$1（Function0），内部再调 Ap.run。
 * 钩这里可保证在物理线程上执行提权/绑核。
 */
@Mixin(targets = "org.valkyrienskies.core.impl.shadow.At$1", remap = false)
public abstract class MixinVsPhysicsThreadLambda {

    @Inject(method = "a()V", at = @At("HEAD"), remap = false, require = 0)
    private void radar$boostBeforeApRun(CallbackInfo ci) {
        PhysicsThreadBooster.applyToCurrentThread();
    }

    @Inject(method = "invoke()Ljava/lang/Object;", at = @At("HEAD"), remap = false, require = 0)
    private void radar$boostInvoke(CallbackInfoReturnable<Object> cir) {
        PhysicsThreadBooster.applyToCurrentThread();
    }
}
