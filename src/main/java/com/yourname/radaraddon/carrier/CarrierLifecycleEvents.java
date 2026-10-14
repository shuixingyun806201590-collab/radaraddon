package com.yourname.radaraddon.carrier;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 航母会话关服清理：维度还在时释放区块票，再清静态会话表。顶层类，无内部类型。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CarrierLifecycleEvents {

    private CarrierLifecycleEvents() {}

    @SubscribeEvent
    public static void onStopping(ServerStoppingEvent event) {
        CarrierSessionManager.shutdown(event.getServer());
    }
}
