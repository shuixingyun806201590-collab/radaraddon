package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.combat.TargetIff;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Contact IDs for virtual units are not VS hull IDs. Resolve the physical shooter or its local station. */
final class CampaignIff {
    private CampaignIff() {}

    static boolean armed(CampaignNode node) {
        return node != null && !node.disabled && node.occupied < 0;
    }

    static TargetIff station(ServerLevel level, CampaignUnit u) {
        return TargetIff.at(level, u.shipId, u.pos);
    }

    static boolean hostile(ServerLevel l, CampaignSavedData d, CampaignNode n, TargetIff station, ServerPlayer p) {
        if (!armed(n) || p == null || !p.isAlive() || p.serverLevel() != l || CampaignIntel.exempt(d,p)) return false;
        if (station.hull() != 0 && TaovAllyIff.isFriendlyPlayer(l, station.hull(), p)) return false;
        long ship = CampaignIntel.playerShip(p);
        return ship == 0 || !protectedHull(l, d, station, ship);
    }

    static boolean protectedHull(ServerLevel l, CampaignSavedData d, TargetIff station, long ship) {
        if (ship == 0) return false;
        LiftFlight lift = CampaignLift.track(l,ship);
        if (lift != null) {
            if (!lift.friendly()) return true; // "friendly" in LiftFlight means on the player's side
            if (lift.plane == null) return false;
            ship = lift.plane.id();
        }
        if (CampaignGepardGun.campaignSide(l,ship) || station.friendly(l,ship)) return true;
        for (ServerPlayer crew : l.players())
            if (CampaignIntel.exempt(d,crew) && CampaignIntel.playerShip(crew) == ship) return true;
        return false;
    }

    static boolean interceptable(ServerLevel l, CampaignUnit radar, Entity e) {
        if (radar == null || e == null || e.getPersistentData().getLong("CampaignSource") != 0) return false;
        if (IncomingMunitionFilter.ignoreForWarnAndAps(l,radar.shipId,radar.pos,e)) return false;
        long launch = IncomingMunitionFilter.resolveLaunchShip(l,e);
        return !CampaignGepardGun.campaignSide(l,launch);
    }
}
