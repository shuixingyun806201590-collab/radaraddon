package com.yourname.radaraddon.crew.backend;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * LOADER-OPEN-1 (card 3.3 r2, ladder level 2 "written last"): the open autoloaders' elevation writes for this tick, applied at
 * the end of the server tick - after every block entity (TAOV's controllers, CBC's mount) has ticked, so the write is the
 * last one. Queued only inside a loading window ({@link CrewAutoloaderRules#inWindow}) or as the one hand-back write. Server
 * thread. Top-level (event bus).
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CrewLoadPitchTick {
    private CrewLoadPitchTick() {}

    private static final Map<CrewLoadGun, Double> PENDING = new LinkedHashMap<>();

    /** Write {@code deg} to {@code gun} at the end of this server tick (the latest call for a gun wins). */
    static void queue(CrewLoadGun gun, double deg) {
        if (gun != null && Double.isFinite(deg)) PENDING.put(gun, deg);
    }

    /** Drop a pending write (the window ended / the gun went before the tick's end). */
    static void cancel(CrewLoadGun gun) {
        PENDING.remove(gun);
    }

    /** Review 2 #1: nothing held or queued survives the server (block entities need not see setRemoved on a stop). */
    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent e) {
        PENDING.clear();
        com.yourname.radaraddon.cannon.ScopeTaovBridge.clearLoad();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        Map<CrewLoadGun, Double> now = new LinkedHashMap<>(PENDING);
        PENDING.clear();
        for (Map.Entry<CrewLoadGun, Double> w : now.entrySet()) {
            if (w.getKey().alive()) w.getKey().writePitch(w.getValue());
        }
    }
}
