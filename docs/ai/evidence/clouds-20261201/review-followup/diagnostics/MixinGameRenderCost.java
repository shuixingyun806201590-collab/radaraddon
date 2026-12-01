package hsebench.mixin;
import hsebench.CloudCpuCost;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="net.minecraft.client.renderer.GameRenderer",remap=false)
public final class MixinGameRenderCost {
 @Inject(method="m_109093_",at=@At("HEAD"),require=1) private void start(CallbackInfo c){CloudCpuCost.start(13);}
 @Inject(method="m_109093_",at=@At("RETURN"),require=1) private void end(CallbackInfo c){CloudCpuCost.end(13);}
}
