package hsebench.mixin;
import hsebench.CloudCpuCost;
import com.mojang.blaze3d.systems.RenderSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="net.minecraft.client.Minecraft",remap=false)
public final class MixinMainTasksCost {
 @Inject(method="m_91383_",at=@At(value="INVOKE",target="Lnet/minecraft/client/Minecraft;m_18699_()V",shift=At.Shift.BEFORE),require=1) private void tasksstart(CallbackInfo c){CloudCpuCost.start(10);}
 @Inject(method="m_91383_",at=@At(value="INVOKE",target="Lnet/minecraft/client/Minecraft;m_18699_()V",shift=At.Shift.AFTER),require=1) private void tasksend(CallbackInfo c){CloudCpuCost.end(10);}
 @Inject(method="m_91383_",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V",shift=At.Shift.BEFORE),require=1) private void limitstart(CallbackInfo c){CloudCpuCost.start(14);}
 @Inject(method="m_91383_",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V",shift=At.Shift.AFTER),require=1) private void limitend(CallbackInfo c){CloudCpuCost.end(14);}
}
