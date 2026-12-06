package com.yourname.radaraddon.mixin.controlcraft;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Pseudo
@Mixin(targets="com.verr1.controlcraft.content.links.integration.LuaBlockEntity",remap=false)
public abstract class MixinCraftLuaBus {
    @Unique private static volatile MethodHandle radar$readMethod,radar$writeMethod;
    @Inject(method="retrieveFrom(Ljava/lang/String;Ljava/lang/String;)D",at=@At("HEAD"),cancellable=true,remap=false,require=1)
    private void radar$craftRead(String device,String port,CallbackInfoReturnable<Double> cir){
        try {
            MethodHandle m=radar$readMethod;
            if(m==null)radar$readMethod=m=MethodHandles.publicLookup().findStatic(Class.forName("com.yourname.radaraddon.testflight.craft.CraftHooks"),"read",MethodType.methodType(double.class,Object.class,String.class,String.class));
            double value=(double)m.invokeExact((Object)this,device,port);if(Double.isFinite(value))cir.setReturnValue(value);
        }catch(Throwable e){throw new IllegalStateException("Craft flight view bridge failed",e);}
    }
    @ModifyVariable(method="propagateTo(Ljava/lang/String;Ljava/lang/String;D)V",at=@At("HEAD"),argsOnly=true,ordinal=0,remap=false,require=1)
    private double radar$craftOutput(double value,String device,String port,double original){
        try {
            MethodHandle m=radar$writeMethod;
            if(m==null)radar$writeMethod=m=MethodHandles.publicLookup().findStatic(Class.forName("com.yourname.radaraddon.testflight.craft.CraftHooks"),"write",MethodType.methodType(double.class,Object.class,String.class,String.class,double.class));
            return (double)m.invokeExact((Object)this,device,port,value);
        }catch(Throwable e){throw new IllegalStateException("Craft flight output bridge failed",e);}
    }
}
