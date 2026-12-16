package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.FlightReadScope;
import com.yourname.radaraddon.world.RiderWorldHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Unknown world fluid is deferred only during a carried player's original body-fluid scan. */
@Mixin(Level.class)
public abstract class MixinLevelRiderFluidNoWait {
    @Inject(method = {"getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;",
            "m_6425_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"},
            at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void radaraddon$fluidCell(BlockPos pos, CallbackInfoReturnable<FluidState> result) {
        if ((Object) this instanceof ServerLevel level && FlightReadScope.fluid() instanceof ServerPlayer player
                && RiderWorldHeight.missingFluidCell(player, level, pos)) {
            com.yourname.radaraddon.world.FlightReadStats.fluid(
                    !com.yourname.radaraddon.world.RiderChunkGate.movingSeat(player, player.getVehicle()));
            result.setReturnValue(Fluids.EMPTY.defaultFluidState());
        }
    }
}
