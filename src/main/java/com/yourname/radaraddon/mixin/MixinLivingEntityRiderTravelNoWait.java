package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.FlightPassengerRead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** Travel performs its own fluid and friction reads, outside Entity's body/eye fluid updates. */
@Mixin(LivingEntity.class)
public abstract class MixinLivingEntityRiderTravelNoWait {
    @Group(name = "radaraddonTravelFluid", min = 1, max = 1)
    @WrapOperation(method = "m_7023_(Lnet/minecraft/world/phys/Vec3;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_6425_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            remap = false, require = 0)
    private FluidState radaraddon$fluidSrg(Level level, BlockPos pos, Operation<FluidState> original) {
        return radaraddon$fluid(level, pos, original);
    }

    @Group(name = "radaraddonTravelFluid", min = 1, max = 1)
    @WrapOperation(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            remap = false, require = 0)
    private FluidState radaraddon$fluidNamed(Level level, BlockPos pos, Operation<FluidState> original) {
        return radaraddon$fluid(level, pos, original);
    }

    @Group(name = "radaraddonTravelFriction", min = 1, max = 1)
    @WrapOperation(method = "m_7023_(Lnet/minecraft/world/phys/Vec3;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$floorSrg(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$floor(level, pos, original);
    }

    @Group(name = "radaraddonTravelFriction", min = 1, max = 1)
    @WrapOperation(method = "travel(Lnet/minecraft/world/phys/Vec3;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$floorNamed(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$floor(level, pos, original);
    }

    @Unique
    private FluidState radaraddon$fluid(Level level, BlockPos pos, Operation<FluidState> original) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && FlightPassengerRead.missingFeetCell(player, server, pos)) return Fluids.EMPTY.defaultFluidState();
        return original.call(level, pos);
    }

    @Unique
    private BlockState radaraddon$floor(Level level, BlockPos pos, Operation<BlockState> original) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && FlightPassengerRead.missingTravelFloor(player, server, pos)) return Blocks.AIR.defaultBlockState();
        return original.call(level, pos);
    }
}
