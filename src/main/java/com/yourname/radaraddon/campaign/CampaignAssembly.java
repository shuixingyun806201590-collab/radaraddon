package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.AIServer;
import com.yourname.radaraddon.arena.TaovAiBridge;
import net.minecraft.server.level.ServerLevel;

import static com.yourname.radaraddon.campaign.CampaignAssemblyWindow.*;

/** Server-thread preflight. TAOV remains the sole owner of pool selection and repair. */
final class CampaignAssembly {
    static final String WAIT = "taov_assembly_wait";
    private CampaignAssembly() {}

    static boolean ready(ServerLevel level, CampaignUnit unit, long clock, boolean mate) {
        boolean probe = mayWait(clock, unit.assemblyUntil, mate);
        boolean replenish = probe && TaovAiBridge.availableInDimension(level) == 0;
        if (!TaovAiBridge.ensurePoolSlot(level)) {
            unit.assemblyUntil = -1;
            unit.diagnostic = "taov_pool_empty";
            return false;
        }
        if (probe && (replenish || awaitingCenter(level))) {
            // A join can itself take a full tick. Never also repair in that tick.
            unit.assemblyUntil = deadline(clock, unit.assemblyUntil);
            unit.diagnostic = WAIT;
            return false;
        }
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
