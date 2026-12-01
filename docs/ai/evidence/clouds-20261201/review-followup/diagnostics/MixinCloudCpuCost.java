package hsebench.mixin;
import hsebench.CloudCpuCost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="com.yourname.radaraddon.dhground.client.cloud.CloudGlState",remap=false)
public final class MixinCloudCpuCost {
 @Inject(method="save",at=@At("HEAD")) private void beforeSave(CallbackInfo c){CloudCpuCost.start(0);}
 @Inject(method="save",at=@At("RETURN")) private void afterSave(CallbackInfo c){CloudCpuCost.end(0);}
 @Inject(method="restore",at=@At("HEAD")) private void beforeRestore(CallbackInfo c){CloudCpuCost.start(1);}
 @Inject(method="restore",at=@At("RETURN")) private void afterRestore(CallbackInfo c){CloudCpuCost.end(1);}
}
