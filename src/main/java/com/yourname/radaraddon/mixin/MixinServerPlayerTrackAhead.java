package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkSendAhead;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VSPEED-3b (see ChunkSendAhead): ServerPlayer.trackChunk only sends the chunk's packet (vanilla 1.20.1; called from
 * ChunkMap.playerLoadedChunk, whose other work, entities, leashes and Forge's watch event, goes on). A chunk that was sent
 * ahead and is still clean is not sent again. Woven into vanilla: may name this mod's classes. Not woven: everything is sent
 * again, as without it.
 */
@Mixin(value = ServerPlayer.class, priority = 1090)
public abstract class MixinServerPlayerTrackAhead {
	@Inject(method = {"trackChunk(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/network/protocol/Packet;)V", "m_184135_(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/network/protocol/Packet;)V"},
		at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$sentAhead(ChunkPos pos, Packet<?> packet, CallbackInfo ci) {
		if (com.yourname.radaraddon.world.FlightChunkRadius.deferTerrain((ServerPlayer) (Object) this, pos)
                || ChunkSendAhead.spare((ServerPlayer) (Object) this, pos)) ci.cancel();
	}

    @Inject(method = {"untrackChunk(Lnet/minecraft/world/level/ChunkPos;)V", "m_9088_(Lnet/minecraft/world/level/ChunkPos;)V"},
            at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$terrainForgotten(ChunkPos pos, CallbackInfo ci) {
        com.yourname.radaraddon.world.FlightChunkRadius.forgotten((ServerPlayer) (Object) this, pos);
    }
}
