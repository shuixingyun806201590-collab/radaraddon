package com.yourname.radaraddon.mixin.taov;

import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The reviewed TAOV actual-or-cached reader tests ticket eligibility, not completion.
 * Keep its own cached provider for pending columns. No changes to assembly or world writes. */
@Pseudo
@Mixin(targets = "com.verr1.taov.foundation.ai.context.IWorld$4", remap = false)
public abstract class MixinTaovReadyWorld {
    @Shadow(remap = false) @Final private ServerLevel val$level;

    @Inject(method = "hasChunk(II)Z", at = @At("RETURN"), cancellable = true, require = 1, remap = false)
    private void radaraddon$requireReadyColumn(int x, int z, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() || val$level.getClass() != ServerLevel.class
                || val$level.isDebug() || !val$level.getServer().isSameThread()) return;
        if (val$level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null)
            result.setReturnValue(false);
    }
}
