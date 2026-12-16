package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.world.FlightReadScope;
import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.RiderWorldHeight;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** The original base-tick body-fluid call covers both Forge overloads and VS's installed hook. */
@Mixin(Entity.class)
public abstract class MixinEntityRiderFluidScope {
    @Group(name = "radaraddonBodyFluidRead", min = 1, max = 1)
    @WrapOperation(method = "m_6075_()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;m_20073_()Z"),
            remap = false, require = 0)
    private boolean radaraddon$fluidBodySrg(Entity entity, Operation<Boolean> original) {
        return radaraddon$fluidBody(entity, original);
    }

    @Group(name = "radaraddonBodyFluidRead", min = 1, max = 1)
    @WrapOperation(method = "baseTick()V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;updateInWaterStateAndDoFluidPushing()Z"),
            remap = false, require = 0)
    private boolean radaraddon$fluidBodyNamed(Entity entity, Operation<Boolean> original) {
        return radaraddon$fluidBody(entity, original);
    }

    @Unique
    private boolean radaraddon$fluidBody(Entity entity, Operation<Boolean> original) {
        Object owner = radaraddon$fluidOwner(entity);
        Object previous = FlightReadScope.enterFluid(owner);
        long start = entity instanceof ServerPlayer && RiderChunkGate.onServerThread() ? System.nanoTime() : 0;
        try { return original.call(entity); }
        finally {
            FlightReadScope.leaveFluid(previous);
            if (start != 0) com.yourname.radaraddon.world.FlightReadStats.finish(start, owner != null);
        }
    }

    @Unique
    private static Object radaraddon$fluidOwner(Entity self) {
        if (self instanceof ServerPlayer player && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && RiderChunkGate.onServerThread() && RiderWorldHeight.fluidPassenger(player, player.getVehicle())) return player;
        // A nested ordinary entity scan must mask an outer passenger's scope too.
        return null;
    }
}
