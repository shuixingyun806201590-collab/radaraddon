package com.yourname.radaraddon.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.yourname.radaraddon.vs2.TurretAudience;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Share one tracked entity identity between the rider offset fix and the VS turret audience. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class MixinOccupiedSeatTracking {
    // The target's package-private field cannot use a shadow alias in Mojmap.
    @Unique private Entity radaraddon$tracked;

    @Inject(method="<init>",at=@At("RETURN"),remap=false,require=1)
    private void radaraddon$capture(ChunkMap map, Entity entity, int radius, int interval, boolean velocity, CallbackInfo ci){
        radaraddon$tracked=entity;
    }

    @ModifyExpressionValue(method={"updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",
            "m_140497_(Lnet/minecraft/server/level/ServerPlayer;)V"},
            at=@At(value="INVOKE",target="Ljava/lang/Math;min(II)I"),remap=false,require=1)
    private int radaraddon$turretRange(int range,ServerPlayer viewer){
        return TurretAudience.range(radaraddon$tracked,viewer,range);
    }

    @ModifyVariable(method = {"updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",
            "m_140497_(Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("STORE"),
            ordinal = 0, remap = false, require = 0)
    private Vec3 radaraddon$occupiedSeatDistance(Vec3 distance, ServerPlayer observer) {
        if (observer.getVehicle() != radaraddon$tracked) return distance;
        var type = ForgeRegistries.ENTITY_TYPES.getKey(radaraddon$tracked.getType());
        return type != null && "create".equals(type.getNamespace()) && "seat".equals(type.getPath())
                ? Vec3.ZERO : distance;
    }
}
