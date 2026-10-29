package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vehicle.wheel.TrackShellScope;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** TR-5 R1 CBC 弹丸 tick 期间不让它把完好履带排的方块拆掉（{@link TrackShellScope}）；平时只比较一个字段。 */
@Mixin(Level.class)
public class MixinTrackShellGuard {
    @Inject(method={"setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z","m_6933_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z"},at=@At("HEAD"),cancellable=true,remap=false,require=0)
    private void radaraddon$trackShellGuard(BlockPos pos,BlockState state,int flags,int depth,CallbackInfoReturnable<Boolean> cir){
        if(TrackShellScope.active()&&TrackShellScope.blocks((Level)(Object)this,pos,state))cir.setReturnValue(false);
    }
}
