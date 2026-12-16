package com.yourname.radaraddon.mixin.vmod;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A VMod preview has no chunk source or network observers. Allow Copycats
 * to finish deserializing the actual material, without dirtying a real world. */
@Pseudo
@Mixin(targets="com.copycatsplus.copycats.foundation.copycat.CCCopycatBlockEntity", remap=false)
abstract class MixinPreviewCopycat {
    @Inject(method="notifyUpdate()V", at=@At("HEAD"), cancellable=true, require=1)
    private void radaraddon$previewOnly(CallbackInfo ci) {
        var level = ((BlockEntity)(Object)this).getLevel();
        if (level != null && level.getClass().getName().equals("net.spaceeye.vmod.rendering.types.special.FakeLevel"))
            ci.cancel();
    }
}
