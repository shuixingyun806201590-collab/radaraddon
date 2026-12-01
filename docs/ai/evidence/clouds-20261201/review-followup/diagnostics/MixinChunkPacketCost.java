package hsebench.mixin;
import hsebench.CloudCpuCost;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="net.minecraft.client.multiplayer.ClientPacketListener",remap=false)
public final class MixinChunkPacketCost {
 @Inject(method="m_183388_",at=@At("HEAD"),require=1) private void start(CallbackInfo c){if(RenderSystem.isOnRenderThread())CloudCpuCost.start(12);}
 @Inject(method="m_183388_",at=@At("RETURN"),require=1) private void end(CallbackInfo c){if(RenderSystem.isOnRenderThread())CloudCpuCost.end(12);}
}
