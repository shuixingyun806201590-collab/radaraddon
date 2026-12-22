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

import java.util.function.Predicate;
import java.util.stream.Stream;

/** Keep the installed suffocation predicate; scope only its synchronous stream traversal. */
@Mixin(Entity.class)
public abstract class MixinEntityRiderWallScope {
    @Group(name = "radaraddonWallRead", min = 1, max = 1)
    @WrapOperation(method = "m_5830_()Z", at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;anyMatch(Ljava/util/function/Predicate;)Z"), remap = false, require = 0)
    private boolean radaraddon$wallSrg(Stream<?> stream, Predicate<?> predicate, Operation<Boolean> original) {
        return radaraddon$wall(stream, predicate, original);
    }

    @Group(name = "radaraddonWallRead", min = 1, max = 1)
    @WrapOperation(method = "isInWall()Z", at = @At(value = "INVOKE",
            target = "Ljava/util/stream/Stream;anyMatch(Ljava/util/function/Predicate;)Z"), remap = false, require = 0)
    private boolean radaraddon$wallNamed(Stream<?> stream, Predicate<?> predicate, Operation<Boolean> original) {
        return radaraddon$wall(stream, predicate, original);
    }

    @Unique
    private boolean radaraddon$wall(Stream<?> stream, Predicate<?> predicate, Operation<Boolean> original) {
        Object previous = FlightReadScope.enterWall(radaraddon$wallOwner((Object) this));
        try { return original.call(stream, predicate); }
        finally { FlightReadScope.leaveWall(previous); }
    }

    @Unique
    private static Object radaraddon$wallOwner(Object self) {
        if (self instanceof ServerPlayer player && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && RiderChunkGate.onServerThread() && RiderWorldHeight.isFlightSeat(player.getVehicle())
                && RiderWorldHeight.fluidPassenger(player, player.getVehicle())) return player;
        // A nested ordinary entity must not inherit the outer passenger's read permission.
        return null;
    }
}
