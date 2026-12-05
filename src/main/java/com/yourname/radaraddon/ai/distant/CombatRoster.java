package com.yourname.radaraddon.ai.distant;

import com.yourname.radaraddon.ai.AiFeud;
import com.yourname.radaraddon.arena.ArenaConfig;
import com.yourname.radaraddon.arena.ArenaOps;
import com.yourname.radaraddon.arena.ArenaParticipant;
import com.yourname.radaraddon.arena.ArenaRoom;
import com.yourname.radaraddon.arena.ArenaState;
import com.yourname.radaraddon.bench.BenchRunner;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.strike.BomberRaidSavedData;
import com.yourname.radaraddon.strike.StrikeZoneSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Server-only ownership. A sensor track, team guess, nearby seat or pilot type cannot enroll a ship. */
record CombatRoster(Object owner, Vec3 center) {
    private static boolean arenaOpen(ServerLevel level) {
        ArenaState state = ArenaRoom.get().state;
        return (state == ArenaState.COUNTDOWN || state == ArenaState.LIVE)
                && ArenaOps.resolveArenaLevel(level.getServer()) == level;
    }

    static void refreshArena(ServerLevel level) {
        if (!arenaOpen(level)) return;
        for (ArenaParticipant seat : ArenaRoom.get().all()) {
            if (seat.isFighter() && !seat.dead && seat.shipEntityId > 0)
                CombatRetention.refresh(level, seat.shipEntityId);
        }
    }

    static CombatRoster find(ServerLevel level, long id) {
        var unit = CampaignRuntime.unit(level, id);
        if (unit != null && unit.shipId == id) {
            return CampaignBodies.combatParticipant(level, id)
                    ? new CombatRoster(unit, CampaignBodies.combatCenter(level, id)) : null;
        }
        if (arenaOpen(level)) {
            for (ArenaParticipant seat : ArenaRoom.get().all()) {
                if (seat.shipEntityId == id && seat.isFighter() && !seat.dead)
                    return new CombatRoster(seat, new Vec3(ArenaConfig.ARENA_ORIGIN_X,
                            ArenaConfig.DEPLOY_Y, ArenaConfig.ARENA_ORIGIN_Z));
            }
        }
        Vec3 benchCenter = BenchRunner.combatCenter(level, id);
        if (benchCenter != null) return new CombatRoster(BenchRunner.roundIdentity(), benchCenter);
        var feud = AiFeud.forShip(level, id);
        if (feud != null) return new CombatRoster(feud, feud.center);
        if (level.dimension() != Level.OVERWORLD) return null;
        StrikeZoneSavedData strikes = StrikeZoneSavedData.get(level);
        if (!strikes.enabled) return null;
        for (var zone : strikes.zones) {
            if (zone.interceptIds.contains(id))
                return new CombatRoster(zone, new Vec3(zone.x, zone.y, zone.z));
        }
        var raid = BomberRaidSavedData.get(level).raid;
        if (raid != null && raid.live) {
            for (var plane : raid.planes) {
                if (plane != null && plane.alive && plane.shipId == id) return new CombatRoster(plane, null);
            }
        }
        return null;
    }
}
