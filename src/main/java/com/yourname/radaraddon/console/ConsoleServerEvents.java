package com.yourname.radaraddon.console;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 操作台服务端事件（FORGE 总线）：tick 末同步、chunk 开始追踪时全量同步面板、下线/停服清静态状态。
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class ConsoleServerEvents {

    private ConsoleServerEvents() {}

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        ConsoleValueFlush.tick(System.currentTimeMillis());
    }

    /** 玩家开始追踪一个块：把块里每块面板的 Parts 全量发给他（TK-007 §3.8 "chunk 开始追踪、读档"）。 */
    @SubscribeEvent
    public static void chunkWatch(ChunkWatchEvent.Watch e) {
        ServerPlayer player = e.getPlayer();
        if (player == null || e.getLevel() == null || e.getPos() == null) return;
        // 只读已加载块（getChunkNow），不触发区块生成
        LevelChunk chunk = e.getLevel().getChunkSource().getChunkNow(e.getPos().x, e.getPos().z);
        if (chunk == null) return;
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be instanceof ConsolePanelBlockEntity panel) ConsoleActServer.syncPanelTo(player, panel);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() != null) ConsoleActServer.forget(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        ConsoleValueFlush.clear();
        ConsoleActServer.clear();
    }
}
