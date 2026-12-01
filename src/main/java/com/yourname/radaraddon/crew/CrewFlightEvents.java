package com.yourname.radaraddon.crew;

import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.yourname.radaraddon.combat.RwrScan;

/** A stamp alone is never a roster admission: pages also require the real live native index and entity. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class CrewFlightEvents {
    private CrewFlightEvents() {}
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent e) {
        if(e.loadedFromDisk() || e.getLevel().isClientSide() || !com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(e.getLevel()))return;
        if(RwrScan.isMunition(e.getEntity()))CrewFlightOrigins.stamp(e.getEntity());
    }
}
