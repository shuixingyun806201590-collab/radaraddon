package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderWorldHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Restore vanilla's out-of-height check at this one eye sample when Canary reads the chunk first. */
@Mixin(Entity.class)
public abstract class MixinRiderWorldEyeBlock {
    @Group(name = "radaraddonWorldEyeSample", min = 1, max = 1)
    @Redirect(method = {"lambda$isInWall$11", "m_201940_"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$eyeSrg(Level level, BlockPos cell, AABB eyeBox, BlockPos sample) {
        return radaraddon$eye(level, cell, eyeBox);
    }

    @Group(name = "radaraddonWorldEyeSample", min = 1, max = 1)
    @Redirect(method = {"lambda$isInWall$11", "m_201940_"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
            remap = false, require = 0)
    private BlockState radaraddon$eyeNamed(Level level, BlockPos cell, AABB eyeBox, BlockPos sample) {
        return radaraddon$eye(level, cell, eyeBox);
    }

    @Unique private BlockState radaraddon$eye(Level level, BlockPos cell, AABB box) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && server.isOutsideBuildHeight(cell)
                && RiderWorldHeight.missingWorldColumn(player, server, cell.getX() >> 4, cell.getZ() >> 4)) {
            if (RiderWorldHeight.TRACE) RiderWorldHeight.trace(true, player, server, cell.getX(), cell.getY(), cell.getZ(), box);
            return Blocks.VOID_AIR.defaultBlockState();
        }
        return level.getBlockState(cell);
    }
}
