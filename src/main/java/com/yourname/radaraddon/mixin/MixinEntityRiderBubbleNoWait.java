package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.FlightPassengerRead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** Keep bubble-column checks local to ready terrain while a passenger is carried in flight. */
@Mixin(Entity.class)
public abstract class MixinEntityRiderBubbleNoWait {
    @Group(name = "radaraddonPassengerBubble", min = 1, max = 1)
    @WrapOperation(method = "m_20305_()Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$bubbleSrg(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$bubble(level, pos, original);
    }

    @Group(name = "radaraddonPassengerBubble", min = 1, max = 1)
    @WrapOperation(method = "isInBubbleColumn()Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$bubbleNamed(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$bubble(level, pos, original);
    }

    @Unique
    private BlockState radaraddon$bubble(Level level, BlockPos pos, Operation<BlockState> original) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && FlightPassengerRead.missingFeetCell(player, server, pos)) return Blocks.AIR.defaultBlockState();
        return original.call(level, pos);
    }
}
