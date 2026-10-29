package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleContent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 客户端 MOD 总线：面板 BER 注册（D1 的面板 BE 类型，部件由 D2a 的 {@link ConsolePanelRenderer} 批画）。 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ConsoleClient {

    private ConsoleClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(ConsoleContent.PANEL_ENTITY, ConsolePanelRenderer::new);
    }
}
