package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.RiderWorldHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** The original legacy floor query drives onChangedBlock's movement effects and enchantments. */
@Mixin(Entity.class)
public abstract class MixinEntityRiderFloorNoWait {
    @Group(name = "radaraddonFloorRead", min = 1, max = 1)
    @WrapOperation(method = "m_217002_()Lnet/minecraft/world/level/block/state/BlockState;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$floorSrg(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$floor(level, pos, original);
    }

    @Group(name = "radaraddonFloorRead", min = 1, max = 1)
    @WrapOperation(method = "getBlockStateOnLegacy()Lnet/minecraft/world/level/block/state/BlockState;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$floorNamed(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$floor(level, pos, original);
    }

    @Unique
    private BlockState radaraddon$floor(Level level, BlockPos pos, Operation<BlockState> original) {
        if ((Object) this instanceof ServerPlayer player && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && level instanceof ServerLevel server && RiderWorldHeight.isFlightSeat(player.getVehicle())
                // Match the no-support getOnPos(0.2F) cell exactly. Cached supporting cells elsewhere
                // and VS-transformed ship cells keep their installed readers.
                && pos.getX() == player.getBlockX() && pos.getZ() == player.getBlockZ()
                && pos.getY() == Mth.floor(player.getY() - (double) 0.2F)
                && RiderWorldHeight.missingWorldColumn(player, server, pos.getX() >> 4, pos.getZ() >> 4)
                && (RiderChunkGate.movingSeat(player, player.getVehicle())
                    || RiderChunkGate.floorGrace(player, pos.getX() >> 4, pos.getZ() >> 4)))
            return Blocks.AIR.defaultBlockState();
        return original.call(level, pos);
    }
}
