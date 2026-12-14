package com.yourname.radaraddon.mixin.vs;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "org.valkyrienskies.physics_api_krunch.KrunchNativePhysicsWorldReference", remap = false)
public abstract class MixinKrunchWorldPreStep {
    @Unique private long radar$partitionNs;
    @Unique private List<?> radar$frameIslands;
    @Unique private MethodHandle radar$publishFrame;
    @Unique private boolean radar$timingFailed;

    @Inject(method = "preStep(Lorg/joml/Vector3dc;D)Ljava/util/List;", at = @At("HEAD"), require = 1, remap = false)
    private void radar$start(CallbackInfoReturnable<?> cir) {
        radar$partitionNs = System.nanoTime();
    }

    @Inject(method = "preStep(Lorg/joml/Vector3dc;D)Ljava/util/List;", at = @At("RETURN"), require = 1, remap = false)
    private void radar$partitioned(CallbackInfoReturnable<?> cir) {
        radar$partitionNs = System.nanoTime() - radar$partitionNs;
        radar$frameIslands = (List<?>) cir.getReturnValue();
    }

    // VS joins the island jobs before world.postStep. Read only the completed Java lists.
    @Inject(method = "postStep()V", at = @At("HEAD"), require = 1, remap = false)
    private void radar$complete(CallbackInfo ci) {
        List<?> batch = radar$frameIslands;
        radar$frameIslands = null;
        if (batch == null || radar$timingFailed) return;
        try {
            if (radar$publishFrame == null) radar$publishFrame = MethodHandles.publicLookup().findStatic(
                    Class.forName("com.yourname.radaraddon.vs2.PhysicsIslandTelemetry"), "complete",
                    MethodType.methodType(void.class, Object.class, List.class, long.class));
            radar$publishFrame.invokeExact((Object) this, batch, radar$partitionNs);
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            radar$timingFailed = true;
            System.getLogger("radaraddon").log(System.Logger.Level.ERROR, "Krunch island telemetry disabled for world", error);
        }
    }
}
