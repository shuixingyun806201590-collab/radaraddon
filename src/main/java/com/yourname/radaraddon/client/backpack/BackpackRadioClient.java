package com.yourname.radaraddon.client.backpack;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 地上背负电台的方块实体渲染注册（BP-1）。顶层类。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BackpackRadioClient {
    private BackpackRadioClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(RadarAddonMod.BACKPACK_RADIO_BE.get(), BackpackRadioBlockRenderer::new);
    }
}
