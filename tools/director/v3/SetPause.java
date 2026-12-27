package field92probe.sight;

import field92probe.V3;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=Minecraft.class,remap=false)
abstract class SetPause {
    // The integrated server uses its normal pause path. Keep client rendering and particle ticks running.
    @Inject(method="m_91104_",at=@At("HEAD"),cancellable=true)
    private void v3$pauseServer(CallbackInfoReturnable<Boolean> ci) {
        if(V3.hold && Thread.currentThread().getName().equals("Server thread"))ci.setReturnValue(true);
    }
}
