package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 近距橙扇已并进 {@link RadarFeedFxRenderer}。类保留以免旧引用/登出路径找不到。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class RadarSearchBeamRenderer {

    private RadarSearchBeamRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
    }
}
