package com.yourname.radaraddon.mixin.controlcraft;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Pseudo
@Mixin(targets="com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit",remap=false)
public abstract class MixinCraftLuaInput {
    @Unique private static volatile MethodHandle radar$inputMethod;
    @Unique private static volatile MethodHandle radar$submitMethod;
    @Unique private static volatile boolean radar$reported;

    @Redirect(method="doTask(I)V", at=@At(value="INVOKE",
            target="Ljava/util/concurrent/ExecutorService;submit(Ljava/util/concurrent/Callable;)Ljava/util/concurrent/Future;"),
            require=1, remap=false)
    private Future<?> radar$queueFlightTask(ExecutorService pool, Callable<?> job) throws Throwable {
        MethodHandle submit=radar$submitMethod;
        if (submit == null) {
            if (radar$reported) return pool.submit(job);
            try {
                radar$submitMethod=submit=MethodHandles.publicLookup().findStatic(
                        Class.forName("com.yourname.radaraddon.testflight.craft.CraftHooks"),"submit",
                        MethodType.methodType(Future.class,Object.class,ExecutorService.class,Callable.class));
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                if (!radar$reported) {
                    radar$reported = true;
                    System.getLogger("radaraddon").log(System.Logger.Level.WARNING,"Flight queue hook unavailable",unavailable);
                }
                return pool.submit(job);
            }
        }
        return (Future<?>)submit.invokeExact((Object)this,pool,job);
    }
    @Inject(method="inputFromJava(Ljava/lang/String;)D",at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void radar$craftInput(String port,CallbackInfoReturnable<Double> cir){
        try {
            MethodHandle m=radar$inputMethod;
            if(m==null)radar$inputMethod=m=MethodHandles.publicLookup().findStatic(Class.forName("com.yourname.radaraddon.testflight.craft.CraftHooks"),"input",MethodType.methodType(double.class,Object.class,String.class));
            double value=(double)m.invokeExact((Object)this,port);if(Double.isFinite(value))cir.setReturnValue(value);
        }catch(Throwable e){throw new IllegalStateException("Craft flight input bridge failed",e);}
    }
}
