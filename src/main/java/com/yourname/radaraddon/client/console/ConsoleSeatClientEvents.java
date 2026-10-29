package com.yourname.radaraddon.client.console;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 席位客户端 FORGE 总线。限幅放在 {@code RenderTickEvent} START：Forge 47.2.0 {@code Minecraft.runTick} 里
 * {@code MouseHandler.turnPlayer} 在它之前、{@code GameRenderer.render} 在它之后，所以每帧鼠标转动后立刻夹回。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ConsoleSeatClientEvents {

    private ConsoleSeatClientEvents() {}

    @SubscribeEvent
    public static void renderTick(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.START) ConsoleSeatView.frame();
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        boolean pressed = false;
        while (ConsoleSeatClient.ZOOM.consumeClick()) pressed = true;
        ConsoleSeatView.tick(pressed);
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        e.setFOV(ConsoleSeatView.fov(e.getFOV()));
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        ConsoleSeatView.reset();
    }
}
