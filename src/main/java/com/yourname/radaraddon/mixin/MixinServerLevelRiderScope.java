package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** VSPEED-2 (see RiderChunkGate): an entity's tick, and a passenger's, bracketed. Woven into vanilla: may name this mod's classes. */
@Mixin(value = ServerLevel.class, priority = 1090)
public abstract class MixinServerLevelRiderScope {
	@Inject(method = {"tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V", "m_8647_(Lnet/minecraft/world/entity/Entity;)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$riderEnter(Entity entity, CallbackInfo ci) {
		RiderChunkGate.enter(entity, 1 | RiderChunkGate.NON_PASSENGER_HOOK);
	}

	@Inject(method = {"tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V", "m_8647_(Lnet/minecraft/world/entity/Entity;)V"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$riderLeave(Entity entity, CallbackInfo ci) {
		RiderChunkGate.leave();
	}

	@Inject(method = {"tickPassenger(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V", "m_8662_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$riderEnterPassenger(Entity vehicle, Entity passenger, CallbackInfo ci) {
		RiderChunkGate.enter(passenger, 1);
	}

	@Inject(method = {"tickPassenger(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V", "m_8662_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$riderLeavePassenger(Entity vehicle, Entity passenger, CallbackInfo ci) {
		RiderChunkGate.leave();
	}
}
