package com.yourname.radaraddon.console;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 操作台部件服务端事件（FORGE 总线）：tick 末部件沉降与值同步、下线/停服清静态状态。
 * chunk 开始追踪的全量同步（面板 + 核心）在 {@link ConsoleEvents#onWatch}，这里不重复发。
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class ConsoleServerEvents {

    private ConsoleServerEvents() {}

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        ConsoleValueFlush.tick(System.currentTimeMillis());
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
