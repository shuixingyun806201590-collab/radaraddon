package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.crew.client.CrewSightHide;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * User 11-19: in an open crew sight this client does not draw its own gun / turret part ({@link CrewSightHide}). Create asks
 * {@code isReadyForRender} before drawing a contraption on both its render paths (the entity renderer and Flywheel's
 * contraption instances); nothing else reads it. Client list; {@code require = 0}: a changed Create only loses the hiding.
 */
@Mixin(value = AbstractContraptionEntity.class, remap = false)
public abstract class MixinContraptionCrewSightHide {
    @Inject(method = "isReadyForRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void radaraddon$crewSightHide(CallbackInfoReturnable<Boolean> cir) {
        if (CrewSightHide.hidesEntity((AbstractContraptionEntity) (Object) this)) cir.setReturnValue(false);
    }
}
