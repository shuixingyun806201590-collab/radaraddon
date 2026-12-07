package com.yourname.radaraddon.mixin.controlcraft;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.*;
import org.joml.Vector3dc;import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;import com.verr1.controlcraft.foundation.data.logical.LogicalFlap;
@Mixin(targets="com.verr1.controlcraft.content.valkyrienskies.controls.InducerControls",remap=false)
public abstract class MixinCraftAeroForce {
@Unique private static java.lang.invoke.MethodHandle radar$aero;
 @Unique private static boolean radar$call(Object subject,Object value,int phase){try{
  if(radar$aero==null)radar$aero=java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.yourname.radaraddon.vs2.VsPhysics"),"craftAero",java.lang.invoke.MethodType.methodType(boolean.class,Object.class,Object.class,int.class));
  return (boolean)radar$aero.invokeExact(subject,value,phase);
 }catch(Throwable e){throw new IllegalStateException("Craft aerodynamic bridge failed",e);}}
 @Inject(method="flapTickControls",at=@At("HEAD"),require=1,remap=false)
 private static void radar$flap(LogicalFlap flap,PhysShipWrapper ship,CallbackInfoReturnable<Vector3dc[]> ci){radar$call(ship,flap,1);}
 @Redirect(method="flapTickControls",at=@At(value="INVOKE",target="Lcom/verr1/controlcraft/foundation/vsapi/PhysShipWrapper;applyInvariantForce(Lorg/joml/Vector3dc;)V"),require=1,remap=false)
 private static void radar$force(PhysShipWrapper ship,Vector3dc value){if(!radar$call(ship,value,2))ship.applyInvariantForce(value);}
 @Redirect(method="flapTickControls",at=@At(value="INVOKE",target="Lcom/verr1/controlcraft/foundation/vsapi/PhysShipWrapper;applyInvariantTorque(Lorg/joml/Vector3dc;)V"),require=1,remap=false)
 private static void radar$torque(PhysShipWrapper ship,Vector3dc value){if(!radar$call(ship,value,3))ship.applyInvariantTorque(value);}
}
