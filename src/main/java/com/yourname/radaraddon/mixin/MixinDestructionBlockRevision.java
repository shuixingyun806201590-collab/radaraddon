package com.yourname.radaraddon.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Invalidate queued cells even when a block is replaced with the same state. */
@Mixin(Level.class)
public class MixinDestructionBlockRevision {
    @Inject(method={"setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z","m_6933_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z"},at=@At("RETURN"),remap=false)
    private void radaraddon$changed(BlockPos pos,BlockState state,int flags,int depth,CallbackInfoReturnable<Boolean> cir){
        if(cir.getReturnValueZ())com.yourname.radaraddon.destruction.WeaponDestructionService.blockChanged((Level)(Object)this,pos);
    }
}
