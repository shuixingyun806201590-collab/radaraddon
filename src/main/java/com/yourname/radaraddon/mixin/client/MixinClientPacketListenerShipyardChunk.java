package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.vsr.ShipChunkPacketCheck;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截船坞截断包。完整的全空区块也可能短于 400 字节，必须交给原版清除旧结构。
 * 禁止内部类。
 */
@Mixin(value = ClientPacketListener.class, priority = 2100)
public abstract class MixinClientPacketListenerShipyardChunk {

    @Unique private long radaraddon$chunkPacketStart, radaraddon$chunkAlloc;

    @Inject(method = {"handleLevelChunkWithLight", "m_183388_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$chunkHandled(ClientboundLevelChunkWithLightPacket pkt, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread() && radaraddon$chunkPacketStart != 0) {
            long now=System.nanoTime();
            com.yourname.radaraddon.world.TerrainPacing.packet(now-radaraddon$chunkPacketStart,now);
            if (radaraddon$chunkAlloc>=0) com.yourname.radaraddon.debug.AirCombatProbe.chunkBytes(
                    com.yourname.radaraddon.debug.AllocationMeter.delta(radaraddon$chunkAlloc));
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
        boolean main=Minecraft.getInstance().isSameThread();
        if (main) {
            radaraddon$chunkPacketStart=System.nanoTime();
            radaraddon$chunkAlloc=com.yourname.radaraddon.debug.AirCombatProbe.enabled()
                    ? com.yourname.radaraddon.debug.AllocationMeter.start() : -1;
        }
        // Only the main-thread pass has the correct dimension and synced biome IDs.
        if (!main || pkt == null || !ShipChunkPacketCheck.far(pkt.getX(), pkt.getZ())) return;
        var buf = pkt.getChunkData().getReadBuffer();
        if (buf.readableBytes() >= ShipChunkPacketCheck.SHORT_LIMIT) return;
        var level = Minecraft.getInstance().level;
        if (level != null) {
            var biomes = level.registryAccess().registryOrThrow(Registries.BIOME).asHolderIdMap();
            if (ShipChunkPacketCheck.complete(buf.nioBuffer(), level.getSectionsCount(),
                    Block.BLOCK_STATE_REGISTRY::byId, BlockState::isAir, biomes.size(), biomes::byId)) return;
        }
        radaraddon$chunkPacketStart = 0;
        ci.cancel();
    }
}
