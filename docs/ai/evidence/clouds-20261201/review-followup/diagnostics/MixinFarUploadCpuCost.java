package hsebench.mixin;
import hsebench.CloudCpuCost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="com.yourname.radaraddon.dhground.client.DhGroundMesh",remap=false)
public final class MixinFarUploadCpuCost {
 @Inject(method="upload",at=@At("HEAD")) private static void before(CallbackInfo c){CloudCpuCost.start(8);}
 @Inject(method="upload",at=@At("RETURN")) private static void after(CallbackInfo c){CloudCpuCost.end(8);}
}
