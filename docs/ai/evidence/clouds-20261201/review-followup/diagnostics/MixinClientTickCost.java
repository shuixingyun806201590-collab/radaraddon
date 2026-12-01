package hsebench.mixin;
import hsebench.CloudCpuCost;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="net.minecraft.client.Minecraft",remap=false)
public final class MixinClientTickCost {
 @Inject(method="m_91398_",at=@At("HEAD"),require=1) private void start(CallbackInfo c){CloudCpuCost.start(9);}
 @Inject(method="m_91398_",at=@At("RETURN"),require=1) private void end(CallbackInfo c){CloudCpuCost.end(9);}
}
