package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.CombatHullTickets;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VS {@code ChunkManagement} 对船坞 chunk {@code updateChunkForced(false)}。
 * 玩家还在船体世界盒附近时卸掉其中一格，中间缺一块，重进存档才恢复。
 */
@Mixin(value = ServerChunkCache.class, priority = 2000)
public abstract class MixinServerChunkCacheShipYardGuard {

    @Inject(
            method = {"updateChunkForced", "m_6692_"},
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void radaraddon$keepLoadedShipYard(ChunkPos pos, boolean add, CallbackInfo ci) {
        if (add || pos == null) return;
        net.minecraft.world.level.Level raw = ((ServerChunkCache) (Object) this).getLevel();
        if (!(raw instanceof ServerLevel level)) return;
        boolean keep = VS2ReflectionHelper.shouldKeepShipyardChunk(level, pos.x, pos.z);
        if (keep) {
            // 只挡住 unforce。不要再 updateChunkForced(true)：Spark 里这会把港口停泊船
            // 的船坞 forced 集单向膨胀到数万块。
            ci.cancel();
        }
    }

    /**
     * VS #1563：实体/弹药票半径盖住船坞后再 {@code removeRegionTicket}，
     * 会在玩家还在船上时卸掉那一体素块。摘票前先 forced 钉住。
     * 4 参是原版（运行时 SRG {@code m_8438_}）；5 参是 Forge 补丁，运行时仍叫原名。
     */
    @Inject(
            method = {
                    "removeRegionTicket(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;)V",
                    "m_8438_(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;)V"
            },
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void radaraddon$keepYardOnTicketRemove4(net.minecraft.server.level.TicketType<?> type,
            ChunkPos pos, int radius, Object value, CallbackInfo ci) {
        if (!CombatHullTickets.isLeaseTicket(type)) radaraddon$keepYard(pos, radius);
    }

    @Inject(
            method = "removeRegionTicket(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;Z)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void radaraddon$keepYardOnTicketRemove5(net.minecraft.server.level.TicketType<?> type,
            ChunkPos pos, int radius, Object value, boolean forceTicks, CallbackInfo ci) {
        if (!CombatHullTickets.isLeaseTicket(type)) radaraddon$keepYard(pos, radius);
    }

    @org.spongepowered.asm.mixin.Unique
    private void radaraddon$keepYard(ChunkPos pos, int radius) {
        if (pos == null) return;
        net.minecraft.world.level.Level raw = ((ServerChunkCache) (Object) this).getLevel();
        if (!(raw instanceof ServerLevel level)) return;
        VS2ReflectionHelper.keepShipyardRegion(level, pos.x, pos.z, radius);
    }
}
