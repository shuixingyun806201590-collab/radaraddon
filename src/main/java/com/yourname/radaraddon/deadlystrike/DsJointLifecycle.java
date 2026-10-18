package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DsJointLifecycle {
    private DsJointLifecycle() {}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase == TickEvent.Phase.END && e.level instanceof ServerLevel l) DsJointTasks.maintain(l);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) { DsJointTasks.clear(e.getLevel()); }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) { DsJointTasks.clearAll(); }
    @SubscribeEvent public static void lost(com.yourname.radaraddon.combat.ShipLostEvent e) { DsJointTasks.lost(e); }
}
