package com.yourname.radaraddon.mixin.vs;

import java.lang.invoke.*;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.valkyrienskies.physics_api.PhysicsWorldReference.PhysicsWorldIsland;
import org.valkyrienskies.physics_api_krunch.KrunchPhysicsWorldSettings;

/** Coroutine instance fields survive a worker switch after yield. Never edit shared world settings. */
@Mixin(targets="org.valkyrienskies.core.impl.shadow.Aq$d$a$1$a", remap=false)
public abstract class MixinVsIslandBudget {
    @Shadow @Final private PhysicsWorldIsland d;
    @Shadow @Final private double f;
    @Unique private static volatile MethodHandle radar$budget;
    @Unique private static volatile boolean radar$disabled;
    @Unique private int radar$count;
    @Unique private double radar$dt;

    // Both the loop bound and interpolation divisor must use the same value.
    @Redirect(method="invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;", require=2, allow=2, remap=false,
            at=@At(value="INVOKE",target="Lorg/valkyrienskies/physics_api_krunch/KrunchPhysicsWorldSettings;getSubSteps()I"))
    private int radar$steps(KrunchPhysicsWorldSettings settings) {
        if (radar$count != 0) return radar$count;
        int base = settings.getSubSteps();
        radar$count = base;
        if (!radar$disabled && base > 4 && f > 0 && f <= 0.025001) {
            try {
                if (radar$budget == null) radar$budget = MethodHandles.publicLookup().findStatic(
                    Class.forName("com.yourname.radaraddon.vs2.PhysicsIslandTelemetry"), "steps",
                    MethodType.methodType(int.class,Object.class,int.class,double.class));
                int n = (int) radar$budget.invokeExact((Object)d,base,f);
                if (n >= 4 && n < base) {
                    radar$count = n;
                    radar$dt = f/n;
                }
            } catch (Throwable t) {
                if (t instanceof VirtualMachineError fatal) throw fatal;
                radar$disabled = true;
                System.getLogger("radaraddon").log(System.Logger.Level.ERROR,"VS island scheduling disabled",t);
            }
        }
        return radar$count;
    }

    @Redirect(method="invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;", require=1, allow=1, remap=false,
            at=@At(value="INVOKE",target="Lorg/valkyrienskies/physics_api/PhysicsWorldReference$PhysicsWorldIsland;subStep(Lorg/joml/Vector3dc;DD)V"))
    private void radar$integrate(PhysicsWorldIsland island, Vector3dc gravity, double dt, double fraction)
            throws org.valkyrienskies.physics_api.UsingDeletedReferenceException {
        island.subStep(gravity, radar$dt > 0 ? radar$dt : dt, fraction);
    }
}
