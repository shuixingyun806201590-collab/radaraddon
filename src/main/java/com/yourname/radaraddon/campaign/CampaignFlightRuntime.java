package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.BvrAirGhost;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** World-owned, ephemeral. No block ticker or fake player drives a campaign fighter. */
public final class CampaignFlightRuntime {
    private final long id;
    private final long generation;
    private long tick = Long.MIN_VALUE;
    private boolean protectedFlight, pilotReported, guardReported;
    private BlockPos reference;
    private long nextReference;

    private CampaignFlightRuntime(CampaignUnit u) {
        id = u.shipId;
        generation = u.generation;
    }

    static boolean fixed(CampaignUnit u) {
        return u.kind == CampaignKind.FIGHTER || u.kind == CampaignKind.BOMBER;
    }

    private static CampaignFlightRuntime current(CampaignUnit u) {
        var flight = u.flightRuntime;
        return flight != null && flight.id == u.shipId && flight.generation == u.generation ? flight : null;
    }

    private static CampaignUnit active(ServerLevel level, long id) {
        if (id <= 0 || !CampaignRuntime.enabled(level)) return null;
        var u = CampaignSavedData.get(level).byShip(id);
        return u != null && u.live() && u.alive() && fixed(u) ? u : null;
    }

    public static boolean schedules(ServerLevel level, long id) {
        var u = active(level, id);
        return u != null && u.kind == CampaignKind.FIGHTER;
    }

    public static boolean managed(ServerLevel level, long id) {
        return active(level,id)!=null;
    }

    public static boolean guarded(ServerLevel level, long id) {
        var u = active(level,id);
        return u != null && guarded(level,u);
    }

    static boolean guarded(ServerLevel level, CampaignUnit u) {
        var flight = current(u);
        long now = level.getGameTime();
        return flight != null && flight.protectedFlight && !u.shell && now >= flight.tick
                && now - flight.tick <= 2 && VsAheadConfig.noNewChunks();
    }

    static void advance(ServerLevel l, CampaignUnit u, Object ship) {
        if (!fixed(u) || u.shell || !u.alive()) return;
        var flight = current(u);
        if (flight == null) u.flightRuntime = flight = new CampaignFlightRuntime(u);
        flight.step(l, u, ship);
    }

    private void step(ServerLevel l, CampaignUnit u, Object ship) {
        long now = l.getGameTime();
        if (tick == now) return;
        tick = now;
        boolean was = protectedFlight;
        protectedFlight = AirCorridor.active(was, u.vel.horizontalDistanceSqr(),
                VsAheadConfig.playerViewSpeed(), VsAheadConfig.noNewSpeed(), VsAheadConfig.onSpeed(),
                VsPhysics.aircraftTerrainReady(l,id), AirRoute.runwayMotion(u) || AirRoute.landing(u));
        if (was != protectedFlight) {
            if (protectedFlight) {
                AmmoChunkLeases.release(l,u.id,LeasePurpose.REPRESENTATION);
                if (!guardReported) {
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Flight85] aircraft {} entered terrain guard {} m/s",id,Math.round(Math.sqrt(u.vel.horizontalDistanceSqr())));
                    guardReported=true;
                }
            }
            else CampaignBodies.lease(l,u);
            AiFarKeep.pulse(l,id,u.pos.x,u.pos.y,u.pos.z);
        }
        if (u.kind != CampaignKind.FIGHTER || CampaignAiPilots.flies(id) || CampaignWreck.falling(u)) return;
        if (now >= nextReference || reference != null && !l.hasChunkAt(reference)) {
            // A blueprint may have no ai_air ticker. Use the actual flight block as the scan origin.
            reference = TaovAirFlightBridge.flightBlock(l, ship);
            if (reference != null && !l.hasChunkAt(reference)) reference=null;
            nextReference = now + (reference == null ? 5 : 40);
        }
        if (reference != null && l.hasChunkAt(reference)) {
            BvrAirGhost.driveCampaign(l, reference, ship, id);
            if (!pilotReported && BvrAirGhost.drivenNow(l,id)) {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Flight85] fighter {} scheduled by campaign",id);
                pilotReported=true;
            }
        }
    }
}
