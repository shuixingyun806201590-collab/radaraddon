package com.yourname.radaraddon.mixin.controlcraft;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Pseudo
@Mixin(targets="com.verr1.controlcraft.foundation.cimulink.core.components.luacuit.Luacuit",remap=false)
public abstract class MixinCraftLuaInput {
    @Unique private static volatile MethodHandle radar$inputMethod;
    @Inject(method="inputFromJava(Ljava/lang/String;)D",at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void radar$craftInput(String port,CallbackInfoReturnable<Double> cir){
        try {
            MethodHandle m=radar$inputMethod;
            if(m==null)radar$inputMethod=m=MethodHandles.publicLookup().findStatic(Class.forName("com.yourname.radaraddon.testflight.craft.CraftHooks"),"input",MethodType.methodType(double.class,Object.class,String.class));
            double value=(double)m.invokeExact((Object)this,port);if(Double.isFinite(value))cir.setReturnValue(value);
        }catch(Throwable e){throw new IllegalStateException("Craft flight input bridge failed",e);}
    }
}
