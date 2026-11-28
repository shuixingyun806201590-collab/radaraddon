package com.yourname.radaraddon.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A Create seat and its own rider are co-located even between VS transform updates. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class MixinOccupiedSeatTracking {
    @Shadow(remap = false, aliases = "entity") @Final private Entity f_140472_;

    @ModifyVariable(method = {"updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",
            "m_140497_(Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("STORE"),
            ordinal = 0, remap = false, require = 0)
    private Vec3 radaraddon$occupiedSeatDistance(Vec3 distance, ServerPlayer observer) {
        if (observer.getVehicle() != f_140472_) return distance;
        var type = ForgeRegistries.ENTITY_TYPES.getKey(f_140472_.getType());
        return type != null && "create".equals(type.getNamespace()) && "seat".equals(type.getPath())
                ? Vec3.ZERO : distance;
    }
}
