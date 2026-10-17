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
        DsHurtReceipts.clearCurrentThread();
        DsWeaponWorldState.unload(event.getLevel());
        if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)
            com.yourname.radaraddon.ai.AiMissileShip.clearWorld(level);
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        DsHurtReceipts.clearCurrentThread();
        DsWeaponWorldState.clear();
        com.yourname.radaraddon.ai.AiMissileShip.clearAll();
    }
    @SubscribeEvent public static void lost(com.yourname.radaraddon.combat.ShipLostEvent event) {
        DsWeaponWorldState.forget(event.targetShipId);
        DsWeaponCooldowns.get(event.level).forget(event.targetShipId);
        var lease = com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot.lease(event.level, event.targetShipId);
        com.yourname.radaraddon.deadlystrike.learn.DsLearnPilot.retire(lease, event.gameTime);
    }
}
