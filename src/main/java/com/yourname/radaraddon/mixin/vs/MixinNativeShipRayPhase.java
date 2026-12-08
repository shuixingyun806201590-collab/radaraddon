package com.yourname.radaraddon.mixin.vs;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Exact VS 2.3 class fingerprint gate lives in RadarMixinPlugin. No hard link to mod classes. */
@Mixin(targets="org.valkyrienskies.core.impl.shadow.Aq", remap=false)
public abstract class MixinNativeShipRayPhase {
    @Shadow @Final private Map<?, ?> h;
    @Unique private static MethodHandle radar$nativeRays;
    @Inject(method="a(Lorg/joml/Vector3dc;DZ)Lorg/valkyrienskies/core/impl/shadow/Ao;",
            at=@At(value="INVOKE", target="Lkotlinx/coroutines/BuildersKt;runBlocking$default(Lkotlin/coroutines/CoroutineContext;Lkotlin/jvm/functions/Function2;ILjava/lang/Object;)Ljava/lang/Object;"),
            require=1, remap=false)
    private void radar$readBeforeSimulation(CallbackInfoReturnable<Object> cir) {
        try {
            if (radar$nativeRays == null) radar$nativeRays = MethodHandles.publicLookup().findStatic(
                    Class.forName("com.yourname.radaraddon.vs2.NativeShipRayBatch"), "drain",
                    MethodType.methodType(void.class, Map.class));
            radar$nativeRays.invokeExact(h);
        } catch (Throwable failure) {
            throw new IllegalStateException("Native ship ray phase bridge failed", failure);
        }
    }
}
