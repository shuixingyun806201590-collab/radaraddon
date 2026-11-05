package com.yourname.radaraddon.console;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 操作台 Forge 总线事件：区块开始追踪补发同步、读档核对、停服清静态状态。 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ConsoleEvents {

    private ConsoleEvents() {}

    @SubscribeEvent
    public static void onWatch(ChunkWatchEvent.Watch e) {
        ConsoleNetwork.sendChunkTo(e.getPlayer(), e.getChunk());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.END) ConsolePanelAudit.drain();
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        ConsolePanelAudit.reset();
        ConsoleLog.reset();
    }
}
