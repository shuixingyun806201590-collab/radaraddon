package com.yourname.radaraddon.mixin.controlcraft;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
@Mixin(targets="com.verr1.controlcraft.content.valkyrienskies.attachments.FlapForceInducer",remap=false)
public abstract class MixinCraftAeroBatch {
@Unique private static java.lang.invoke.MethodHandle radar$aero;
 @Unique private static boolean radar$call(Object subject,Object value,int phase){try{
  if(radar$aero==null)radar$aero=java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.yourname.radaraddon.vs2.VsPhysics"),"craftAero",java.lang.invoke.MethodType.methodType(boolean.class,Object.class,Object.class,int.class));
  return (boolean)radar$aero.invokeExact(subject,value,phase);
 }catch(Throwable e){throw new IllegalStateException("Craft aerodynamic bridge failed",e);}}
 @Inject(method="applyControlWithOther",at=@At("HEAD"),require=1,remap=false)
 private void radar$begin(@Coerce Object ship,@Coerce Object lookup,CallbackInfo ci){radar$call(ship,null,0);}
 @Inject(method="applyControlWithOther",at=@At("RETURN"),require=1,remap=false)
 private void radar$end(@Coerce Object ship,@Coerce Object lookup,CallbackInfo ci){radar$call(ship,null,4);}
}
