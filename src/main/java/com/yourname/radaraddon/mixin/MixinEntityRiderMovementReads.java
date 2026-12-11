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
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The environment reads following travel's fluid check; movement and ship collision still execute. */
@Mixin(Entity.class)
public abstract class MixinEntityRiderMovementReads {
    @Shadow(aliases = "f_185934_", remap = false) private BlockState feetBlockState;

    @Inject(method = {"getFeetBlockState()Lnet/minecraft/world/level/block/state/BlockState;",
            "m_146900_()Lnet/minecraft/world/level/block/state/BlockState;"},
            at = @At("HEAD"), cancellable = true, remap = false, require = 1, allow = 1)
    private void radaraddon$feet(CallbackInfoReturnable<BlockState> cir) {
        // Preserve a populated vanilla cache; never store a temporary missing-column answer into it.
        if (feetBlockState == null && (Object) this instanceof ServerPlayer player
                && player.level() instanceof ServerLevel server
                && FlightPassengerRead.missingFeetCell(player, server, player.blockPosition()))
            cir.setReturnValue(Blocks.AIR.defaultBlockState());
    }

    @Group(name = "radaraddonMoveFloor", min = 1, max = 1)
    @WrapOperation(method = "m_6478_(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", ordinal = 0),
            remap = false, require = 0)
    private BlockState radaraddon$moveSrg(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$moveFloor(level, pos, original);
    }

    @Group(name = "radaraddonMoveFloor", min = 1, max = 1)
    @WrapOperation(method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", ordinal = 0),
            remap = false, require = 0)
    private BlockState radaraddon$moveNamed(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$moveFloor(level, pos, original);
    }

    @Group(name = "radaraddonMoveSpeed", min = 2, max = 2)
    @WrapOperation(method = "m_6041_()F", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$speedSrg(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$speedCell(level, pos, original);
    }

    @Group(name = "radaraddonMoveSpeed", min = 2, max = 2)
    @WrapOperation(method = "getBlockSpeedFactor()F", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$speedNamed(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$speedCell(level, pos, original);
    }

    @Unique
    private BlockState radaraddon$moveFloor(Level level, BlockPos pos, Operation<BlockState> original) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && FlightPassengerRead.missingMoveFloor(player, server, pos)) return Blocks.AIR.defaultBlockState();
        return original.call(level, pos);
    }

    @Group(name = "radaraddonMoveSupport", min = 1, max = 1)
    @WrapOperation(method = "m_216986_(F)Lnet/minecraft/core/BlockPos;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$supportSrg(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$supportCell(level, pos, original);
    }

    @Group(name = "radaraddonMoveSupport", min = 1, max = 1)
    @WrapOperation(method = "getOnPos(F)Lnet/minecraft/core/BlockPos;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$supportNamed(Level level, BlockPos pos, Operation<BlockState> original) {
        return radaraddon$supportCell(level, pos, original);
    }

    @Unique
    private BlockState radaraddon$supportCell(Level level, BlockPos pos, Operation<BlockState> original) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && FlightPassengerRead.missingSupportCell(player, server, pos)) return Blocks.AIR.defaultBlockState();
        return original.call(level, pos);
    }

    @Unique
    private BlockState radaraddon$speedCell(Level level, BlockPos pos, Operation<BlockState> original) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && (FlightPassengerRead.missingFeetCell(player, server, pos)
                || FlightPassengerRead.missingTravelFloor(player, server, pos))) return Blocks.AIR.defaultBlockState();
        return original.call(level, pos);
    }

    @Group(name = "radaraddonInsideReady", min = 1, max = 1)
    @WrapOperation(method = "m_20101_()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_46832_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$insideSrg(Level level, BlockPos from, BlockPos to, Operation<Boolean> original) {
        return radaraddon$insideReady(level, from, to, original);
    }

    @Group(name = "radaraddonInsideReady", min = 1, max = 1)
    @WrapOperation(method = "checkInsideBlocks()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;hasChunksAt(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$insideNamed(Level level, BlockPos from, BlockPos to, Operation<Boolean> original) {
        return radaraddon$insideReady(level, from, to, original);
    }

    @Unique
    private boolean radaraddon$insideReady(Level level, BlockPos from, BlockPos to, Operation<Boolean> original) {
        if (!original.call(level, from, to)) return false;
        return !((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && FlightPassengerRead.missingInsideArea(player, server, from, to));
    }
}
