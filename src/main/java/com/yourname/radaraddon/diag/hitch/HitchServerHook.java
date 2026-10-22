package com.yourname.radaraddon.diag.hitch;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Server ticks for /hitch (single player: the integrated server runs in the client's JVM). Idle unless a recording is on. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class HitchServerHook {
    private static long tickStart, gcStart;

    private HitchServerHook() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void start(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.START || !HitchSession.on()) return;
        HitchSampler.bindServer(Thread.currentThread());
        tickStart = System.nanoTime();
        gcStart = HitchSession.gcMillis();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !HitchSession.on() || tickStart == 0) return;
        long now = System.nanoTime();
        double ms = (now - tickStart) / 1e6;
        HitchSession.tick(ms);
        if (ms > HitchSession.tickLimit()) {
            var server = e.getServer();
            String ctx = server == null ? "" : String.format(java.util.Locale.ROOT, "玩家 %d", server.getPlayerCount());
            HitchSession.serverHitch(tickStart, now, ms, HitchSession.gcMillis() - gcStart, ctx);
        }
        tickStart = 0;
    }
}
