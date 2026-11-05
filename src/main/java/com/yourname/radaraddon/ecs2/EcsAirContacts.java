package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.aps.EcsRadarMemory;
import com.yourname.radaraddon.aps.EcsRadarVisibility;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Hostile AI aircraft / drones as ECS radar measurements (same hostility rule as the CIWS air scan).
 * The ship cache is the candidate list only; a track exists only after the bound antenna's beam,
 * range, occlusion and RF gates pass, exactly like a missile track.
 */
public final class EcsAirContacts {
    /** Largest hull extent (blocks) still called a drone. */
    public static final double DRONE_MAX_EXTENT = 6.0;

    private EcsAirContacts() {}

    /** @return probes spent */
    public static int observe(ServerLevel sl, ScanContext ctx, long ownShipId, EcsRadarMemory memory, long now, int budget) {
        int probes = 0;
        // IFF-1b: a ground console takes its area code (StationIff); before, off a hull no IFF test ran on aircraft at all.
        int ownCode = com.yourname.radaraddon.combat.IncomingMunitionFilter.defenderCode(sl, ownShipId, ctx.origin, 0);
        for (VsShipCache.CachedShip s : VsShipCache.queryAround(sl, ctx.origin, ctx.maxRange, Double.NEGATIVE_INFINITY)) {
            if (probes >= budget) break;
            if (!hostileAircraft(sl, ownShipId, ownCode, s.id())) continue;
            Vec3 p = s.pos();
            if (!ctx.inSector(p)) continue;
            probes++;
            if (!EcsRadarVisibility.detects(ctx, p, s.id())) continue;
            boolean drone = Math.max(s.dx(), Math.max(s.dy(), s.dz())) <= DRONE_MAX_EXTENT;
            Vec3 v = s.vel() == null ? Vec3.ZERO : s.vel().scale(1.0 / 20.0);
            memory.observe(Ecs2Station.airId(s.id()), p, v,
                    drone ? EcsThreatClass.DRONE.tag : EcsThreatClass.AIRCRAFT.tag, now);
        }
        return probes;
    }

    static boolean hostileAircraft(ServerLevel sl, long ownShipId, int ownCode, long id) {
        if (id <= 0L || id == ownShipId) return false;
        if (ownCode != 0 && IffRegistry.get(sl, id) == ownCode) return false;
        if (!AiCombatMass.isTaovAi(id)) return false;
        if (!AiCombatMass.isTaovAi(ownShipId) && TaovAllyIff.isPlayerSideAi(sl, id)) return false;
        if (ownShipId != 0L && (IffRegistry.isFriend(sl, ownShipId, id) || TaovAllyIff.isSameTeamOrAlly(sl, ownShipId, id))) return false;
        return TaovAllyIff.isAircraft(sl, id);
    }
}
