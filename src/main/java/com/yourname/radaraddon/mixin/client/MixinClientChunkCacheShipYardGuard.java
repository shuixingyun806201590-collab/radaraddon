package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vsr.ShipChunkPacketCheck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * 服务端 forget 船坞 chunk 后，客户端网格缺一块。玩家还在船体旁边时不要 drop。
 * 缓存入口也校验短包，允许完整清空包更新已有网格。
 */
@Mixin(value = ClientChunkCache.class, priority = 2100)
public abstract class MixinClientChunkCacheShipYardGuard {

    @Inject(
            method = {"drop", "m_104455_"},
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void radaraddon$keepShipYard(int x, int z, CallbackInfo ci) {
        net.minecraft.world.level.BlockGetter raw = ((ClientChunkCache) (Object) this).getLevel();
        if (!(raw instanceof Level level)) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc == null ? null : mc.player;
        if (player == null) return;
        boolean keep = VS2ReflectionHelper.shouldKeepShipyardChunkForViewer(
                level, x, z, player.getX(), player.getY(), player.getZ());
        if (keep) {
            ci.cancel();
        }
    }

    @Inject(
            method = {
                    "replaceWithPacketData",
                    "m_194116_"
            },
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void radaraddon$skipTinyFarChunk(int x, int z, FriendlyByteBuf buf, CompoundTag tag,
                                            Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> extra,
                                            CallbackInfoReturnable<LevelChunk> cir) {
        if (buf == null || !ShipChunkPacketCheck.far(x, z)
                || buf.readableBytes() >= ShipChunkPacketCheck.SHORT_LIMIT) return;
        ClientChunkCache cache = (ClientChunkCache) (Object) this;
        if (cache.getLevel() instanceof Level level) {
            var biomes = level.registryAccess().registryOrThrow(Registries.BIOME).asHolderIdMap();
            if (ShipChunkPacketCheck.complete(buf.nioBuffer(), level.getSectionsCount(),
                    Block.BLOCK_STATE_REGISTRY::byId, BlockState::isAir, biomes.size(), biomes::byId)) return;
        }
        // Direct callers bypassing the packet listener get the previous chunk or null.
        cir.setReturnValue(cache.getChunk(x, z, ChunkStatus.FULL, false));
    }
}
