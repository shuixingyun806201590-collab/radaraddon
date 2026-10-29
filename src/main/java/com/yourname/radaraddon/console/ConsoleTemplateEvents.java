package com.yourname.radaraddon.console;

import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** D6 Forge 总线事件：数据包模板读入（随 /reload）、下线 / 停服清限速表与模板表。 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ConsoleTemplateEvents {

    private ConsoleTemplateEvents() {}

    @SubscribeEvent
    public static void onReload(AddReloadListenerEvent e) {
        e.addListener(new ConsoleTemplates());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() != null) ConsoleTemplateServer.forget(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        ConsoleTemplateServer.clear();
        ConsoleTemplates.reset();
    }
}
