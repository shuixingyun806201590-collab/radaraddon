package com.yourname.radaraddon;

import com.yourname.radaraddon.client.Sapfir23Model;
import com.yourname.radaraddon.client.Sapfir23Renderer;
import com.yourname.radaraddon.client.N001Model;
import com.yourname.radaraddon.client.N001Renderer;
import com.yourname.radaraddon.client.TieredAirborneRadarModels;
import com.yourname.radaraddon.client.TieredAirborneRadarRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer;

/**
 * Client-side 事件注册 —— 只会在客户端加载，避免 Dedicated Server 上 ClassNotFoundException。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class RadarAddonClientEvents {

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(RadarAddonMod.SAPFIR_23_ENTITY.get(), Sapfir23Renderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.N001_ENTITY.get(), N001Renderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.ZHUK_ME_ENTITY.get(), TieredAirborneRadarRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.N011M_BARS_ENTITY.get(), TieredAirborneRadarRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.N035_IRBIS_ENTITY.get(), TieredAirborneRadarRenderer::new);
        event.registerBlockEntityRenderer(RadarAddonMod.N036_BYELKA_ENTITY.get(), TieredAirborneRadarRenderer::new);
        event.registerEntityRenderer(
                RadarAddonMod.GUIDED_SHELL_ENTITY.get(),
                BigCannonProjectileRenderer::new
        );
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(Sapfir23Model.INSTANCE);
        event.registerReloadListener(N001Model.INSTANCE);
        event.registerReloadListener(TieredAirborneRadarModels.INSTANCE);
    }
}
