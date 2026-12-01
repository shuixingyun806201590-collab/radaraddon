package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkSendSpread;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VSPEED-3 (see ChunkSendSpread): a chunk coming into a fast player's view is owed instead of sent at once; one owed and
 * leaving the view is not taken back; one vanilla sends by another way (it has just become ready) is no longer owed.
 * Woven into vanilla: may name this mod's classes. No other mixin of this mod targets these two methods (checked 11-23).
 */
@Mixin(value = ChunkMap.class, priority = 1090)
public abstract class MixinChunkMapSendSpread {
	@Inject(method = {"updateChunkTracking(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/ChunkPos;Lorg/apache/commons/lang3/mutable/MutableObject;ZZ)V",
		"m_183754_(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/ChunkPos;Lorg/apache/commons/lang3/mutable/MutableObject;ZZ)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$spreadSends(ServerPlayer player, ChunkPos pos, MutableObject<ClientboundLevelChunkWithLightPacket> packet, boolean wasLoaded, boolean load, CallbackInfo ci) {
		if (load && !wasLoaded) {
			if (!com.yourname.radaraddon.world.FlightChunkRadius.manages(player)
                    && ChunkSendSpread.defer((ChunkMap) (Object) this, player, pos.x, pos.z)) ci.cancel();
		} else if (!load && wasLoaded) {
			boolean held = ChunkSendSpread.forget((ChunkMap) (Object) this, player, pos.x, pos.z);
            com.yourname.radaraddon.world.FlightChunkRadius.forgotten(player, pos);
            if (held) ci.cancel();
		}
	}

	@Inject(method = {"playerLoadedChunk(Lnet/minecraft/server/level/ServerPlayer;Lorg/apache/commons/lang3/mutable/MutableObject;Lnet/minecraft/world/level/chunk/LevelChunk;)V",
		"m_183760_(Lnet/minecraft/server/level/ServerPlayer;Lorg/apache/commons/lang3/mutable/MutableObject;Lnet/minecraft/world/level/chunk/LevelChunk;)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$sentAnotherWay(ServerPlayer player, MutableObject<ClientboundLevelChunkWithLightPacket> packet, LevelChunk chunk, CallbackInfo ci) {
		ChunkSendSpread.sent(player, chunk.getPos());
	}
}
