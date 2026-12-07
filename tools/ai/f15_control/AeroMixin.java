package f15bench.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="com.verr1.controlcraft.content.valkyrienskies.attachments.FlapForceInducer",remap=false)
public abstract class AeroMixin {
 @Unique private static java.lang.reflect.Method bench$record;
 @Inject(method="applyControlWithOther",at=@At("RETURN"),require=1,remap=false)
 private void bench$sample(@Coerce Object ship,@Coerce Object lookup,CallbackInfo ci){
  if(!"true".equalsIgnoreCase(System.getenv("F15_AERO")))return;
  try{if(bench$record==null)bench$record=Class.forName("f15bench.AeroRecorder").getMethod("record",Object.class,Object.class);bench$record.invoke(null,ship,this);}catch(Exception e){throw new RuntimeException(e);}
 }
}
