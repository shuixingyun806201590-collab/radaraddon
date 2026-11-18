package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkDemand;
import com.yourname.radaraddon.world.FastPlayerPlace;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.Ticket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * VSPEED-2 (see ChunkDemand): a world's ticket updates, bracketed, so that what the player ticket tracker does in them is known to be
 * this world's; every ticket put on or taken off a chunk, for the view tickets of other mods' own kind (C2ME's); and every
 * player put into or taken out of a chunk, for the too-fast ones (see FastPlayerPlace). Woven into vanilla: may name this
 * mod's classes.
 */
@Mixin(value = DistanceManager.class, priority = 1090)
public abstract class MixinDistanceManagerDemandScope {
	@Inject(method = {"runAllUpdates(Lnet/minecraft/server/level/ChunkMap;)Z", "m_140805_(Lnet/minecraft/server/level/ChunkMap;)Z"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$demandBegin(ChunkMap map, CallbackInfoReturnable<Boolean> cir) {
		ChunkDemand.begin(this);
	}

	@Inject(method = {"addTicket(JLnet/minecraft/server/level/Ticket;)V", "m_140784_(JLnet/minecraft/server/level/Ticket;)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$viewTicketAdd(long pos, Ticket<?> ticket, CallbackInfo ci) {
		if (ChunkDemand.interceptView(this, pos, ticket, true)) ci.cancel();
	}

	@Inject(method = {"removeTicket(JLnet/minecraft/server/level/Ticket;)V", "m_140818_(JLnet/minecraft/server/level/Ticket;)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$viewTicketRemove(long pos, Ticket<?> ticket, CallbackInfo ci) {
		if (ChunkDemand.interceptView(this, pos, ticket, false)) ci.cancel();
	}

	@Inject(method = {"addPlayer(Lnet/minecraft/core/SectionPos;Lnet/minecraft/server/level/ServerPlayer;)V", "m_140802_(Lnet/minecraft/core/SectionPos;Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$fastPlayerIn(SectionPos at, ServerPlayer player, CallbackInfo ci) {
		if (FastPlayerPlace.add(this, at, player)) ci.cancel();
	}

	@Inject(method = {"removePlayer(Lnet/minecraft/core/SectionPos;Lnet/minecraft/server/level/ServerPlayer;)V", "m_140828_(Lnet/minecraft/core/SectionPos;Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$fastPlayerOut(SectionPos at, ServerPlayer player, CallbackInfo ci) {
		if (FastPlayerPlace.remove(this, at, player)) ci.cancel();
	}

	@Inject(method = {"runAllUpdates(Lnet/minecraft/server/level/ChunkMap;)Z", "m_140805_(Lnet/minecraft/server/level/ChunkMap;)Z"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$demandEnd(ChunkMap map, CallbackInfoReturnable<Boolean> cir) {
		ChunkDemand.end();
	}
}
