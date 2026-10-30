package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleContent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 客户端 MOD 总线：面板 BER（部件，D2a {@link ConsolePanelRenderer}）与核心 BER（全台线缆，D2b {@link ConsoleCableRenderer}）注册。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ConsoleClient {

    private ConsoleClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(ConsoleContent.PANEL_ENTITY, ConsolePanelRenderer::new);
        e.registerBlockEntityRenderer(ConsoleContent.CORE_ENTITY, ConsoleCableRenderer::new);
    }
}
