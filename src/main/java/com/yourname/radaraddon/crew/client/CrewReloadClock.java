package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewSightRules;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * User 11-19 (the arcade camera's reload arc): how far the gun's load has come, from what the status packet already says - the
 * game time the gun was last seen emptied (fired) and one load cycle as last seen (fired -> loaded on this ship; the
 * autoloader's ~7 s before any). No wire change. Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CrewReloadClock {
    private CrewReloadClock() {}

    private static long ship = Long.MIN_VALUE, emptiedAt = Long.MIN_VALUE;
    private static long weaponEpoch=Long.MIN_VALUE;
    private static boolean wasLoaded, fired;
    private static double cycle = CrewSightRules.RELOAD_DEFAULT;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        CrewGunStatusPacket s = CrewGunView.status();
        if (s == null || mc.level == null) {
            ship = Long.MIN_VALUE;
            return;
        }
        long now = mc.level.getGameTime();
        boolean loaded = (s.flags & CrewGunStatusPacket.F_LOADED) != 0;
        if (s.shipId != ship || s.weaponEpoch!=weaponEpoch) {
            ship = s.shipId;
            weaponEpoch=s.weaponEpoch;
            cycle=CrewSightRules.RELOAD_DEFAULT;
            wasLoaded = loaded;
            fired = false;
            emptiedAt = loaded ? Long.MIN_VALUE : now;
            return;
        }
        if (!loaded && wasLoaded) {
            emptiedAt = now;
            fired = true;
        } else if (loaded && !wasLoaded && fired) {
            cycle = CrewSightRules.learnReload(cycle, now - emptiedAt);
            fired = false;
        }
        if (!loaded && emptiedAt == Long.MIN_VALUE) emptiedAt = now;
        wasLoaded = loaded;
    }

    /** The reload arc now, 0..1 ({@link CrewSightRules#reloadArc}). */
    public static double arc(Minecraft mc, float pt) {
        CrewGunStatusPacket s = CrewGunView.status();
        if (s == null || mc.level == null) return 0;
        boolean loaded = (s.flags & CrewGunStatusPacket.F_LOADED) != 0;
        double since = emptiedAt == Long.MIN_VALUE ? 0 : mc.level.getGameTime() + pt - emptiedAt;
        return CrewSightRules.reloadArc(loaded, s.reason, since, cycle);
    }
}
