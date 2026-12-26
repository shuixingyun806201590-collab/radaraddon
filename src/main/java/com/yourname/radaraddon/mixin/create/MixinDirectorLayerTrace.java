package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.render.ContraptionRenderingWorld;
import com.yourname.radaraddon.client.director.DirectorTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ContraptionRenderingWorld.class, remap=false)
abstract class MixinDirectorLayerTrace {
    @Inject(method="renderLayer", at=@At("RETURN"), require=0)
    private void director$layer(CallbackInfo ci) {
        DirectorTrace.flywheelPass();
    }
}
