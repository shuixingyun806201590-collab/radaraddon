package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkDemand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VSPEED-2 (see ChunkDemand): vanilla is about to give a view chunk its player ticket, or to take it back; while the
 * player is too fast for the chunk to be made, the giving is held back. Woven into vanilla: may name this mod's classes.
 */
@Mixin(targets = "net.minecraft.server.level.DistanceManager$PlayerTicketTracker", priority = 1090)
public abstract class MixinPlayerTicketTrackerNoNewWhileFast {
	@Inject(method = {"onLevelChange(JIZZ)V", "m_140918_(JIZZ)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$noNewWhileFast(long pos, int level, boolean had, boolean has, CallbackInfo ci) {
		if (had != has && ChunkDemand.intercept(this, pos, has)) ci.cancel();
	}
}
