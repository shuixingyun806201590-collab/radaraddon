package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.FastPlayerPlace;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VSPEED-2 (see FastPlayerPlace): vanilla following a player's move, bracketed, so that the "out of the old chunk" and
 * "into the new" it tells the distance manager are known to be the two halves of one move. Woven into vanilla: may name
 * this mod's classes.
 */
@Mixin(value = ChunkMap.class, priority = 1090)
public abstract class MixinChunkMapFastPlayerMove {
	@Inject(method = {"move(Lnet/minecraft/server/level/ServerPlayer;)V", "m_140184_(Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$fastMoveBegin(ServerPlayer player, CallbackInfo ci) {
		FastPlayerPlace.moveBegin(player);
	}

	@Inject(method = {"move(Lnet/minecraft/server/level/ServerPlayer;)V", "m_140184_(Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$fastMoveEnd(ServerPlayer player, CallbackInfo ci) {
		FastPlayerPlace.moveEnd();
	}
}
