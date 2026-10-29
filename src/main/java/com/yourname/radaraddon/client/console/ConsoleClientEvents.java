package com.yourname.radaraddon.client.console;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 客户端 FORGE 总线：准星点 / 滚轮 / 拖动 tick / 断线清理（照 {@code SensorDisplayClientEvents}）。 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ConsoleClientEvents {

    private ConsoleClientEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void rightClick(PlayerInteractEvent.RightClickBlock e) {
        ConsoleClientInteract.onRightClick(e);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        ConsoleClientInteract.onScroll(e);
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.END) ConsoleClientInteract.tick();
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        ConsoleClientInteract.reset();
        ConsoleClientLease.clear();
        ConsoleCrtRenderer.reset();
        ConsoleCoreDisplayCache.clear();
    }
}
