package com.yourname.radaraddon.ai.ground.ifv;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;

/** One live deployment. A missing lease is different from a stale lease or a ship returned to the pool. */
record GroundHull(long id, Object ship, int side, String team, String binding, StalkerCore body) {
    static GroundHull read(ServerLevel level, long id) {
        Object ship = VsPhysics.loadedShipById(level, id);
        if (ship == null || GroundTankSpawner.building(level, id)
                || com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties.wreck(level, id)) return null;
        var pool = AIServer.MANAGER;
        int side = FriendlyArmor.armorSide(level, id);
        String team = "";
        if (pool != null && pool.isAI(id)) {
            if (pool.isInPool(id) || pool.getLevelOf(id).orElse(null) != level) return null;
            var network = pool.getNetworkOf(id);
            var info = network == null ? null : network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
            if (info == null) return null;
            team = info.team == null ? "" : info.team;
            if (side == 0) {
                if (info.isFriendly || info.hired) side = 1;
                else if (!team.isBlank() || "radaraddon".equals(info.namespace) && !"truck".equalsIgnoreCase(info.name)
                        && (GroundGuardCombat.hasCore(level, id) || GroundIfvCombat.hasCore(level, id))) side = -1;
            }
        }
        // A bound articulated body supplies its own live deployment token and solid aim point.
        // Its presence is never required for ordinary ships.
        StalkerCore body = StalkerCore.bound(id);
        if (body != null) {
            int live = body.targetSide(level, ship);
            if (live == 0 || side != 0 && side != live) return null;
            return new GroundHull(id, ship, live, team, body.contactKey(), body);
        }
        String binding = FriendlyArmor.groundBinding(level, id);
        return binding == null ? null : new GroundHull(id, ship, side, team, binding, null);
    }
}
