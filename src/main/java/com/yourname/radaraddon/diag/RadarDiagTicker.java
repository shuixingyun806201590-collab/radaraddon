package com.yourname.radaraddon.diag;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 诊断 tick。关着时只读开关。没有内部类。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadarDiagTicker {

    private RadarDiagTicker() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            if (!RadarDiagGate.on()) return;
            RadarDiagHealth.markStart();
            return;
        }
        if (event.phase != TickEvent.Phase.END) return;
        if (RadarDiagGate.on()) {
            RadarDiagHealth.markEnd(event.getServer().getTickCount());
        }
        if (RadarDiagPack.pending()) {
            RadarDiagPack.drain(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        RadarDiagGate.set(false);
        RadarDiagWorker.stop();
        com.yourname.radaraddon.vs2.VS2ReflectionHelper.resetLookupHotpath();
    }
}
