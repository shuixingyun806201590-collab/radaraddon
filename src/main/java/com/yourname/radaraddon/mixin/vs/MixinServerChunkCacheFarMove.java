package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * TAOV {@code AiBoundFakePlayer} 同一 tick 内先 {@code teleportTo} 炸裂的
 * {@code positionInWorld}，再 {@code ServerChunkCache.move} 生成主世界区块，
 * C2ME Aquifer 下标溢出。织进原版，可以硬引用 radaraddon。不要内部类。
 * <p>
 * 09:38 藏宝图崩服：登陆/追踪票会在 {@code move} 之前按炸裂坐标
 * {@code addRegionTicket}，所以票也要拦。船坞 2.8e7 低于 {@code TRANSFORM_KILL}。
 */
@Mixin(value = ServerChunkCache.class, priority = 2100)
public abstract class MixinServerChunkCacheFarMove {

    @Inject(
            method = {
                    "move(Lnet/minecraft/server/level/ServerPlayer;)V",
                    "m_8385_(Lnet/minecraft/server/level/ServerPlayer;)V"
            },
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$skipLethalPlayerMove(ServerPlayer player, CallbackInfo ci) {
        if (FarCoordEntityGuard.blockChunkMove(player)) {
            ci.cancel();
        }
    }

    @Inject(
            method = {
                    "addRegionTicket(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;)V",
                    "m_8387_(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;)V"
            },
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$skipLethalTicket4(TicketType<?> type, ChunkPos pos, int radius, Object value,
            CallbackInfo ci) {
        if (FarCoordEntityGuard.blockChunkTicket(pos)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "addRegionTicket(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;Z)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void radaraddon$skipLethalTicket5(TicketType<?> type, ChunkPos pos, int radius, Object value,
            boolean forceTicks, CallbackInfo ci) {
        if (FarCoordEntityGuard.blockChunkTicket(pos)) {
            ci.cancel();
        }
    }
}
