package com.yourname.radaraddon.mixin.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.yourname.radaraddon.client.director.DirectorTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ContraptionMatrices.class, remap=false)
abstract class MixinDirectorCreateTrace {
    @Inject(method="setup", at=@At("RETURN"), require=0)
    private void director$layer(PoseStack p, AbstractContraptionEntity part, CallbackInfo ci) {
        DirectorTrace.layer(part);
    }
}
