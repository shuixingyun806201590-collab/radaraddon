package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.AIServer;
import com.yourname.radaraddon.arena.TaovAiBridge;
import net.minecraft.server.level.ServerLevel;

import static com.yourname.radaraddon.campaign.CampaignAssemblyWindow.*;

/** Server-thread preflight. Fixed-wing aircraft prepare a specific world-local blank before publication. */
final class CampaignAssembly {
    static final String WAIT = "taov_assembly_wait";
    private CampaignAssembly() {}

    static boolean ready(ServerLevel level, CampaignSavedData data, CampaignUnit unit, boolean mate) {
        long clock = data.clock;
        int available = TaovAiBridge.availableInDimension(level);
        if (available < 0) {
            unit.assemblyUntil = -1;
            unit.diagnostic = "taov_pool_unavailable";
            return false;
        }
        if (available==0 && CampaignFlightRuntime.fixed(unit)) data.airframes.staging.forecast(unit,clock);
        if (available == 0 || data.hullSupply.joinedAt(clock)
                || (!CampaignFlightRuntime.fixed(unit) && mayWait(clock, unit.assemblyUntil, false) && awaitingCenter(level))) {
            // No creation, reservation, repair, orphan or failure penalty in the
            // cold path. Only the dispatcher may replenish a missing blank.
            if (unit.assemblyUntil < 0) unit.assemblyUntil = clock + (available == 0 ? 100 : MAX_WAIT);
            data.hullSupply.request(unit, clock, mate);
            unit.diagnostic = WAIT;
            return false;
        }
        if (CampaignFlightRuntime.fixed(unit) && !data.airframes.prepare(level,data,unit,mate)) return false;
        unit.assemblyUntil = -1;
        return true;
    }

    private static boolean awaitingCenter(ServerLevel level) {
        // 0.7.21 uses availableAI.stream().findAny() on the server thread.
        // Its current first entry is only a hint, not a reservation. Recheck
        // each tick and never hold an ID or mutate the pool across ticks.
        var pool = AIServer.MANAGER;
        if (pool == null) return false;
        var available = pool.listAvailableAI();
        if (available.isEmpty() || available.get(0) == null) return false;
        long id = available.get(0);
        var data = pool.getDataOf(id).orElse(null);
        if (data == null || data.center == null || pool.getLevelOf(id).orElse(null) != level
                || pool.getShipOf(id).isEmpty()) return false;
        // VS #1563: adding/removing ordinary terrain tickets inside the
        // shipyard can damage voxels. Only observe VS's own loading progress.
        // Neighbouring chunks of a blank hull may not exist until repair.
        return level.getChunkSource().getChunkNow(data.center.getX() >> 4, data.center.getZ() >> 4) == null;
    }
}
