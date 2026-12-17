package com.yourname.radaraddon.mixin.vmod;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copycats writes the preview material map before this point. The remaining
 * model notifications, dirty marking and lighting require a live world. */
@Pseudo
@Mixin(targets="com.copycatsplus.copycats.utility.BlockEntityUtils", remap=false)
abstract class MixinPreviewRedraw {
    @Inject(method="redraw(Lnet/minecraft/world/level/block/entity/BlockEntity;)V",
            at=@At(value="INVOKE", target="Lnet/minecraft/world/level/Level;m_5776_()Z"),
            cancellable=true, require=1)
    private static void radaraddon$previewMaterialOnly(BlockEntity be, CallbackInfo ci) {
        var level = be.getLevel();
        if (level != null && level.getClass().getName().equals("net.spaceeye.vmod.rendering.types.special.FakeLevel"))
            ci.cancel();
    }
}
