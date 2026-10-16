package com.yourname.radaraddon.display;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 停服清 TAC-OS 服务端静态表（单机换档不串桌面/战略视角）。双端都会加载：禁止引用 client 类；没有内部类。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TacOsServerStopReset {

    private TacOsServerStopReset() {}

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        TacOsDesktopIndex.clearAll();
        TacOsStratIndex.clearAll();
    }
}
