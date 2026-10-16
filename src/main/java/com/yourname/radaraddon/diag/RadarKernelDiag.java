package com.yourname.radaraddon.diag;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.sensor.RadarKernelStats;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Folds kernel samples into one total at the end of each server tick. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadarKernelDiag {
    private RadarKernelDiag() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) RadarKernelStats.endTick();
    }

    @SubscribeEvent
    public static void onStop(ServerStoppedEvent event) {
        RadarKernelStats.reset();
    }
}
