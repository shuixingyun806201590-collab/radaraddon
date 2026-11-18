package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** VSPEED-2 (see RiderChunkGate): a player's own tick, bracketed (players are ticked from their connection, not with the world's entities). */
@Mixin(value = ServerPlayer.class, priority = 1090)
public abstract class MixinServerPlayerRiderScope {
	@Inject(method = {"doTick()V", "m_9240_()V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$riderEnter(CallbackInfo ci) {
		RiderChunkGate.enter((ServerPlayer) (Object) this, 2);
	}

	@Inject(method = {"doTick()V", "m_9240_()V"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$riderLeave(CallbackInfo ci) {
		RiderChunkGate.leave();
	}
}
