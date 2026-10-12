package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.Level;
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
 * 截断的远距区块包（C2ME IOBE 144/304 字节）不要覆盖已有网格。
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
        int n = buf == null ? -1 : buf.readableBytes();
        boolean far = Math.abs(x) >= 100_000 || Math.abs(z) >= 100_000;
        if (!(far && n >= 0 && n < 400)) {
            return;
        }
        LevelChunk have = ((ClientChunkCache) (Object) this).getChunk(x, z, ChunkStatus.FULL, false);
        if (have != null) {
            cir.setReturnValue(have);
        }
    }
}
