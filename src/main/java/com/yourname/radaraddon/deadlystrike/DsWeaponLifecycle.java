package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Runtime caches are discarded on unload; no pending fire command is replayed. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DsWeaponLifecycle {
    private DsWeaponLifecycle() {}
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        DsWeaponWorldState.unload(event.getLevel());
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        DsWeaponWorldState.clear();
    }
    @SubscribeEvent public static void lost(com.yourname.radaraddon.combat.ShipLostEvent event) {
        DsWeaponWorldState.forget(event.targetShipId);
    }
}
