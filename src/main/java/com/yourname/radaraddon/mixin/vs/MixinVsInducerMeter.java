package com.yourname.radaraddon.mixin.vs;

import java.lang.invoke.*;
import kotlin.jvm.functions.Function1;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

@Mixin(targets="org.valkyrienskies.core.impl.shadow.Aq", remap=false)
public abstract class MixinVsInducerMeter {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private java.util.concurrent.ConcurrentLinkedQueue<?> c;
    @Unique private static volatile MethodHandle radar$queue;
    @Unique private long radar$nextSample;
    @Unique private long radar$step;
    @Unique private static volatile MethodHandle radar$select;
    @Unique private static volatile boolean radar$direct;
    @Unique private ShipForcesInducer radar$source(ShipForcesInducer source, PhysShip ship, boolean lookup) {
        if (radar$direct) return source;
        try {
            if (radar$select == null) radar$select = MethodHandles.publicLookup().findStatic(
                    Class.forName("com.yourname.radaraddon.vs2.GiantBuoyancy"), "select",
                    MethodType.methodType(ShipForcesInducer.class, ShipForcesInducer.class, PhysShip.class,
                            long.class, boolean.class));
            return (ShipForcesInducer)radar$select.invokeExact(source,ship,radar$step,lookup);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError fatal) throw fatal;
            radar$direct = true;
            System.getLogger("radaraddon").log(System.Logger.Level.WARNING,"VS force cache disabled",t);
            return source;
        }
    }
    @org.spongepowered.asm.mixin.injection.Inject(method="a(Lorg/joml/Vector3dc;DZ)Lorg/valkyrienskies/core/impl/shadow/Ao;",
            at=@At("HEAD"),require=1,remap=false)
    private void radar$backlog(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Object> cir) {
        radar$step++;
        long now=System.nanoTime();
        if (radar$failed || now-radar$nextSample<0) return;
        radar$nextSample=now+100_000_000L;
        try {
            if (radar$queue==null) radar$queue=MethodHandles.publicLookup().findStatic(
                    Class.forName("com.yourname.radaraddon.vs2.ShipCostMeter"),"queue",
                    MethodType.methodType(void.class,java.util.Queue.class));
            radar$queue.invokeExact((java.util.Queue)c);
        } catch (Throwable t) { radar$fail(t); }
    }
    @Unique private static volatile MethodHandle radar$meter;
    @Unique private static volatile MethodHandle radar$enabled;
    @Unique private static volatile boolean radar$failed;
    @Unique private static long radar$begin() {
        if (radar$failed) return 0;
        try {
            if (radar$enabled == null) {
                Class<?> owner = Class.forName("com.yourname.radaraddon.vs2.ShipCostMeter");
                radar$meter = MethodHandles.publicLookup().findStatic(owner,"inducer",
                        MethodType.methodType(void.class,long.class,Class.class,long.class));
                radar$enabled = MethodHandles.publicLookup().findStatic(owner,"enabled",MethodType.methodType(boolean.class));
            }
            return (boolean)radar$enabled.invokeExact() ? System.nanoTime() : 0;
        } catch (Throwable t) { radar$fail(t); return 0; }
    }

    @Unique private static void radar$end(long start, PhysShip ship, ShipForcesInducer source) {
        if (start == 0) return;
        long ns = System.nanoTime()-start;
        try { radar$meter.invokeExact(ship.getId(),source.getClass(),ns); }
        catch (Throwable t) { radar$fail(t); }
    }
    @Unique private static void radar$fail(Throwable t) {
        if (t instanceof VirtualMachineError fatal) throw fatal;
        radar$failed = true;
        System.getLogger("radaraddon").log(System.Logger.Level.ERROR,"VS inducer meter disabled",t);
    }

    // VSafe redirects both invocations. Time the composed call, including its safety checks.
    @WrapOperation(method="a(Lorg/joml/Vector3dc;DZ)Lorg/valkyrienskies/core/impl/shadow/Ao;",require=1,allow=1,remap=false,
            at=@At(value="INVOKE",target="Lorg/valkyrienskies/core/api/ships/ShipForcesInducer;applyForces(Lorg/valkyrienskies/core/api/ships/PhysShip;)V"))
    private void radar$plain(ShipForcesInducer source, PhysShip ship, Operation<Void> original) {
        long start=radar$begin();
        try {
            var selected = radar$source(source,ship,false);
            if (selected != null) original.call(selected,ship);
        } finally { radar$end(start,ship,source); }
    }

    @WrapOperation(method="a(Lorg/joml/Vector3dc;DZ)Lorg/valkyrienskies/core/impl/shadow/Ao;",require=1,allow=1,remap=false,
            at=@At(value="INVOKE",target="Lorg/valkyrienskies/core/api/ships/ShipForcesInducer;applyForcesAndLookupPhysShips(Lorg/valkyrienskies/core/api/ships/PhysShip;Lkotlin/jvm/functions/Function1;)V"))
    private void radar$lookup(ShipForcesInducer source, PhysShip ship, Function1<? super Long,? extends PhysShip> lookup,
                              Operation<Void> original) {
        long start=radar$begin();
        try {
            var selected = radar$source(source,ship,true);
            if (selected != null) original.call(selected,ship,lookup);
        } finally { radar$end(start,ship,source); }
    }
}
