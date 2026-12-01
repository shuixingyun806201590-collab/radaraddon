package hsebench.mixin;
import hsebench.CloudCpuCost;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="com.mojang.blaze3d.platform.Window",remap=false)
public final class MixinPresentCost {
 @Inject(method="m_85435_",at=@At("HEAD"),require=1) private void start(CallbackInfo c){CloudCpuCost.start(11);}
 @Inject(method="m_85435_",at=@At("RETURN"),require=1) private void end(CallbackInfo c){CloudCpuCost.end(11);}
}
