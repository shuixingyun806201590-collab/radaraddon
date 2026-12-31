package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.FlightPassengerRead;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** Avoid entering modded rain/roof readers for a flying passenger's unready world column. */
@Mixin(Entity.class)
public abstract class MixinEntityRiderRainNoWait {
    @Group(name = "radaraddonPassengerRain", min = 2, max = 2)
    @WrapOperation(method = "m_20285_()Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;m_46758_(Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$rainSrg(Level level, BlockPos pos, Operation<Boolean> original) {
        return radaraddon$rain(level, pos, original);
    }

    @Group(name = "radaraddonPassengerRain", min = 2, max = 2)
    @WrapOperation(method = "isInRain()Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;isRainingAt(Lnet/minecraft/core/BlockPos;)Z"),
            remap = false, require = 0)
    private boolean radaraddon$rainNamed(Level level, BlockPos pos, Operation<Boolean> original) {
        return radaraddon$rain(level, pos, original);
    }

    @Unique
    private boolean radaraddon$rain(Level level, BlockPos pos, Operation<Boolean> original) {
        if ((Object) this instanceof ServerPlayer player && level instanceof ServerLevel server
                && FlightPassengerRead.missingRainCell(player, server, pos)) return false;
        if (level.isClientSide) {
            int wet = com.yourname.radaraddon.campaign.soldier.SoldierRain.sample((Entity)(Object)this, level, pos);
            if (wet >= 0) return wet != 0;
        }
        return original.call(level, pos);
    }
}
