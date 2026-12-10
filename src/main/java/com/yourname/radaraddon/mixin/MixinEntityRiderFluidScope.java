package com.yourname.radaraddon.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yourname.radaraddon.world.FlightReadScope;
import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.RiderWorldHeight;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Covers the original Forge fluid scan and VS's installed after-scan hook, without skipping either. */
@Mixin(Entity.class)
public abstract class MixinEntityRiderFluidScope {
    @WrapMethod(method = "updateFluidHeightAndDoFluidPushing()V", remap = false, require = 1)
    private void radaraddon$allFluidReader(Operation<Void> original) {
        Object previous = FlightReadScope.enterFluid(radaraddon$fluidOwner());
        try { original.call(); }
        finally { FlightReadScope.leaveFluid(previous); }
    }

    @WrapMethod(method = "updateFluidHeightAndDoFluidPushing(Ljava/util/function/Predicate;)V", remap = false, require = 1)
    private void radaraddon$fluidReader(Predicate<?> predicate, Operation<Void> original) {
        Object previous = FlightReadScope.enterFluid(radaraddon$fluidOwner());
        try { original.call(predicate); }
        finally { FlightReadScope.leaveFluid(previous); }
    }

    @Unique
    private Object radaraddon$fluidOwner() {
        Entity self = (Entity) (Object) this;
        if (self instanceof ServerPlayer player && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && RiderChunkGate.onServerThread() && RiderWorldHeight.isFlightSeat(player.getVehicle())
                && RiderChunkGate.movingSeat(player, player.getVehicle())) return player;
        // A nested ordinary entity scan must mask an outer passenger's scope too.
        return null;
    }
}
