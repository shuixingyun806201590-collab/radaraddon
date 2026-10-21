package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client side of ContraptionBlockEntitySwap: the block-changed packet carries the state only, so the matching block
 * entity is rebuilt here (fleet launcher racks draw their missiles from it). Top-level class.
 */
@Mixin(value = AbstractContraptionEntity.class, remap = false)
public abstract class MixinContraptionBlockChangeBe {

    @Inject(method = "handleBlockChange", at = @At("TAIL"), require = 0)
    private void radaraddon$syncBlockEntity(BlockPos localPos, BlockState newState, CallbackInfo ci) {
        AbstractContraptionEntity self = (AbstractContraptionEntity) (Object) this;
        com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.sync(self.getContraption(), self.level(),
                localPos, newState, null);
    }
}
