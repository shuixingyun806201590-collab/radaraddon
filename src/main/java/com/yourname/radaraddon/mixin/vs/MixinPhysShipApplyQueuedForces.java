package com.yourname.radaraddon.mixin.vs;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.physics_api.PhysicsBodyReference;

/** Observation only. Never suppress, defer or replay queued forces. */
@Mixin(targets = "org.valkyrienskies.core.impl.game.ships.PhysShipImpl", remap = false)
public abstract class MixinPhysShipApplyQueuedForces {
    @Shadow @Final private long id;
    @Shadow @Final private PhysicsBodyReference<?> rigidBodyReference;
    @Unique private static MethodHandle radar$observeBody;
    @Unique private static boolean radar$observeFailed;

    @Unique private int radar$forces;
    @Unique private int radar$torques;
    @Inject(method={"applyInvariantForce","applyRotDependentForce","applyInvariantForceToPos","applyRotDependentForceToPos"},
        at=@At("RETURN"), require=4, remap=false)
    private void radar$countForce(CallbackInfo ci) { radar$forces++; }
    @Inject(method={"applyInvariantTorque","applyRotDependentTorque"},at=@At("RETURN"), require=2, remap=false)
    private void radar$countTorque(CallbackInfo ci) { radar$torques++; }

    @Inject(method = "applyQueuedForces()V", at = @At("RETURN"), require = 1, remap = false)
    private void radar$flushed(CallbackInfo ci) {
        if (radar$observeFailed) return;
        try {
            if (radar$observeBody == null) radar$observeBody = MethodHandles.publicLookup().findStatic(
                    Class.forName("com.yourname.radaraddon.vs2.PhysicsIslandTelemetry"), "observe",
                    MethodType.methodType(void.class, Object.class, long.class, int.class, int.class));
            radar$observeBody.invokeExact((Object) rigidBodyReference, id, radar$forces, radar$torques);
            radar$forces = radar$torques = 0;
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            radar$observeFailed = true;
            System.getLogger("radaraddon").log(System.Logger.Level.ERROR, "Krunch body telemetry disabled", error);
        }
    }
}
