package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * C2ME 在船坞坐标把区块包截成 144/304 字节。不要把截断包交给 replaceWithPacketData。
 * 禁止内部类。
 */
@Mixin(value = ClientPacketListener.class, priority = 2100)
public abstract class MixinClientPacketListenerShipyardChunk {

    @Unique private long radaraddon$chunkPacketStart;

    @Inject(method = {"handleLevelChunkWithLight", "m_183388_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$chunkHandled(ClientboundLevelChunkWithLightPacket pkt, CallbackInfo ci) {
        if (radaraddon$chunkPacketStart != 0 && Minecraft.getInstance().isSameThread()) {
            CombatPerfProbe.end(CombatPerfProbe.CHUNK_PACKET_NS, radaraddon$chunkPacketStart);
            CombatPerfProbe.count(CombatPerfProbe.CHUNK_PACKET_COUNT);
            radaraddon$chunkPacketStart = 0;
        }
    }

    @Inject(
            method = {"handleLevelChunkWithLight", "m_183388_"},
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void radaraddon$dropTinyFarChunk(ClientboundLevelChunkWithLightPacket pkt, CallbackInfo ci) {
        // Netty dispatches the same packet again on the render thread. Only time that pass.
        long start = CombatPerfProbe.start();
        if (start != 0 && Minecraft.getInstance().isSameThread()) radaraddon$chunkPacketStart = start;
        if (pkt == null) {
            return;
        }
        int x = pkt.getX();
        int z = pkt.getZ();
        if (Math.abs(x) < 100_000 && Math.abs(z) < 100_000) {
            return;
        }
        int n = -1;
        try {
            n = pkt.getChunkData().getReadBuffer().readableBytes();
        } catch (Throwable ignored) {
        }
        if (n >= 0 && n < 400) {
            if (start != 0 && Minecraft.getInstance().isSameThread()) radaraddon$chunkPacketStart = 0;
            ci.cancel();
        }
    }
}
