package com.yourname.radaraddon.mixin.vmod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preview deserializers may call setChanged. There is no chunk to mark dirty
 * or comparator to update in this exact VMod rendering level. */
@Mixin(value=BlockEntity.class, remap=false)
abstract class MixinPreviewDirty {
    @Inject(method={
        "setChanged(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",
        "m_155232_(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"
    }, at=@At("HEAD"), cancellable=true, require=1)
    private static void radaraddon$previewDirty(Level level, BlockPos pos, BlockState state, CallbackInfo ci) {
        if (level != null && level.getClass().getName().equals("net.spaceeye.vmod.rendering.types.special.FakeLevel"))
            ci.cancel();
    }
}
