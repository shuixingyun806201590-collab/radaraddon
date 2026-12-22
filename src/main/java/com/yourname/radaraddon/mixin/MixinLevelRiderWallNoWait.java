package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.FlightReadScope;
import com.yourname.radaraddon.world.RiderWorldHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only unknown cells touching the carried player's body or eye probe defer the original suffocation check. */
@Mixin(Level.class)
public abstract class MixinLevelRiderWallNoWait {
    @Inject(method = {"getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
            "m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"},
            at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void radaraddon$wallCell(BlockPos pos, CallbackInfoReturnable<BlockState> result) {
        if ((Object) this instanceof ServerLevel level && FlightReadScope.wall() instanceof ServerPlayer player
                && RiderWorldHeight.missingWallCell(player, level, pos))
            result.setReturnValue(Blocks.AIR.defaultBlockState());
    }
}
