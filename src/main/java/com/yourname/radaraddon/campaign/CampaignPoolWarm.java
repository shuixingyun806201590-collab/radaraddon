package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.TaovAiBridge;
import net.minecraft.server.level.ServerLevel;

/**
 * Keeps SPARE blank hulls in TAOV's pool, built in quiet moments (user 10-25; hitch 10-25: AIPool.joinPool took up to 1.9 s inside
 * materialization, i.e. the moment reinforcements, a formation or the transport appeared). A spawn then takes a ready hull and only
 * the blueprint goes on. One hull per WARM_EVERY ticks at most, only with no battle, no recent hit, a healthy server tick and room
 * in this tick's budget. Top-level class.
 */
final class CampaignPoolWarm {
    private CampaignPoolWarm() {}

    static final int SPARE = 3;
    static final long WARM_EVERY = 200, QUIET = 600;
    static final float TICK_MS = 35f;
    private static boolean logged;

    static void tick(ServerLevel l, CampaignSavedData d) {
        if (d.clock % WARM_EVERY != 0 || !quiet(d) || l.getServer().getAverageTickTime() > TICK_MS || !CampaignBudget.idle()) return;
        // joinBlank can synchronously create shipyard chunks even on an idle
        // 20 TPS server. A moving pilot is not a quiet moment. Real requests
        // still use CampaignAssembly, including an empty pool and formation mates.
        if (!CampaignAssemblyWindow.canWarm(
                com.yourname.radaraddon.world.FlightWorkPressure.active(),
                com.yourname.radaraddon.world.FlightWorkPressure.level())) return;
        int spare = TaovAiBridge.availableInDimension(l);
        if (spare < 0 || spare >= SPARE) return;
        if (!CampaignBudget.take()) return;
        long t0 = System.nanoTime();
        if (TaovAiBridge.joinBlank(l) && !logged) {
            logged = true;
            RadarAddonMod.LOGGER.info("Campaign: TAOV pool warmed ahead of need ({} -> {} spare hulls, {} ms; logged once)",
                    spare, TaovAiBridge.availableInDimension(l), (System.nanoTime() - t0) / 1_000_000L);
        }
    }

    /** No node fighting, no campaign unit hit in the last QUIET ticks. */
    static boolean quiet(CampaignSavedData d) {
        for (CampaignNode n : d.nodes.values()) if (n.battleStart >= 0) return false;
        for (CampaignUnit u : d.units.values()) if (u.alive() && d.clock - u.lastHit < QUIET) return false;
        return true;
    }
}
