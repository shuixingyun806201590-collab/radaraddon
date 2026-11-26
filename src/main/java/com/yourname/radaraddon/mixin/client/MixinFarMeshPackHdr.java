package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.dhground.client.DhGroundPackHdr;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional Oculus 1.20.1-new stage; missing target never breaks the base game. */
@Pseudo
@Mixin(targets="net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap=false)
public abstract class MixinFarMeshPackHdr {
    @Inject(method="finalizeLevelRendering", at=@At("HEAD"), require=0, remap=false)
    private void radaraddon$beforeComposite(CallbackInfo ci) {
        DhGroundPackHdr.beforeComposite(this);
    }
}
