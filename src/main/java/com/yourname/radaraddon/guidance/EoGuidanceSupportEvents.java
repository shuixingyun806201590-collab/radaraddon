package com.yourname.radaraddon.guidance;

import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 停服清 {@link EoGuidanceSupport}（独立顶层类，EventBus 订阅不嵌套）。 */
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EoGuidanceSupportEvents {
    private EoGuidanceSupportEvents() {}

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        EoGuidanceSupport.clear();
    }
}
