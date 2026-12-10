package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The inner eye lookup is also called for each position transformed by VS. */
@Mixin(value = Entity.class, priority = 1100)
public abstract class MixinContraptionEyeFluid {
    @Group(name = "radaraddonEyeFluid", min = 1, max = 1)
    @Redirect(method = "m_20323_()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_6425_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            remap = false, require = 0)
    private FluidState radaraddon$eyeFluidSrg(Level level, BlockPos pos) {
        return radaraddon$loadedEyeFluid(level, pos);
    }

    @Group(name = "radaraddonEyeFluid", min = 1, max = 1)
    @Redirect(method = "updateFluidOnEyes()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            remap = false, require = 0)
    private FluidState radaraddon$eyeFluidDev(Level level, BlockPos pos) {
        return radaraddon$loadedEyeFluid(level, pos);
    }

    @Unique
    private FluidState radaraddon$loadedEyeFluid(Level level, BlockPos pos) {
        // A pending ticket is not a ready column. VS also invokes this lookup at transformed
        // ship positions, so only the moving passenger's own missing world cells may defer it.
        if ((Object) this instanceof net.minecraft.server.level.ServerPlayer player
                && level instanceof ServerLevel server
                && com.yourname.radaraddon.world.RiderWorldHeight.missingFluidCell(player, server, pos)) {
            return Fluids.EMPTY.defaultFluidState();
        }
        if (((Object) this instanceof AbstractContraptionEntity
                || this instanceof com.yourname.radaraddon.world.LoadedEyeFluidProbe)
                && level instanceof ServerLevel server
                && server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
            return Fluids.EMPTY.defaultFluidState();
        }
        return level.getFluidState(pos);
    }
}
