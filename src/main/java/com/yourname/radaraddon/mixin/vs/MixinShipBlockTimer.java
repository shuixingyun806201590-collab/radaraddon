package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.IslandSourceTrace;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Non-exclusive observations on either side of the actual Mojmap/SRG ticker invocation. */
@Mixin(targets="net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity",remap=false)
public abstract class MixinShipBlockTimer {
    @Shadow(aliases="f_156428_",remap=false) @Final private BlockEntity blockEntity;
    @Unique private long radar$start;

    @Inject(method={"tick()V","m_142224_()V"},require=0,remap=false,at={
        @At(value="INVOKE", target="Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"),
        @At(value="INVOKE", target="Lnet/minecraft/world/level/block/entity/BlockEntityTicker;m_155252_(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V")})
    private void radar$startBlock(CallbackInfo ci) {
        radar$start=IslandSourceTrace.measuring(blockEntity) ? System.nanoTime() : 0;
    }

    @Inject(method={"tick()V","m_142224_()V"},require=0,remap=false,at={
        @At(value="INVOKE",shift=At.Shift.AFTER, target="Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"),
        @At(value="INVOKE",shift=At.Shift.AFTER, target="Lnet/minecraft/world/level/block/entity/BlockEntityTicker;m_155252_(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V")})
    private void radar$finishBlock(CallbackInfo ci) {
        if(radar$start!=0) {
            long elapsed=System.nanoTime()-radar$start;
            radar$start=0;
            IslandSourceTrace.record(blockEntity,elapsed);
        }
    }
}
