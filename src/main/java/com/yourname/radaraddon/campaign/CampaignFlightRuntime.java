package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.BvrAirGhost;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.FighterAirBrainBlockEntity;
import com.yourname.radaraddon.deadlystrike.DsAirPilotClaim;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.server.level.ServerLevel;

/** World-owned, ephemeral. No block ticker or fake player drives a campaign fighter. */
public final class CampaignFlightRuntime {
    private final long id;
    private final long generation;
    private long tick = Long.MIN_VALUE;
    private boolean protectedFlight, pilotReported, guardReported;
    private BlockPos reference;
    private BlockEntity brain;
    private long nextReference;
    private long guardHoldUntil = Long.MIN_VALUE;
    private long progressTick = Long.MIN_VALUE;
    private double progressX, progressZ;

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

    public static boolean ownsBrain(ServerLevel l, long id, BlockEntity be) {
        var u = active(l,id);
        if (u == null || u.kind != CampaignKind.FIGHTER) return false;
        var flight = current(u);
        return u.shell || flight != null && flight.brain == be;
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
        boolean stalled = false;
        if (was && u.pos != null) {
            if (progressTick == Long.MIN_VALUE || now < progressTick) {
                progressTick = now;
                progressX = u.pos.x;
                progressZ = u.pos.z;
            } else if (now - progressTick >= 10) {
                double dx = u.pos.x - progressX, dz = u.pos.z - progressZ;
                if (dx * dx + dz * dz < 16.0) {
                    stalled = true;
                    guardHoldUntil = now + 100;
                }
                progressTick = now;
                progressX = u.pos.x;
                progressZ = u.pos.z;
            }
        } else {
            progressTick = Long.MIN_VALUE;
        }
        boolean holdGuard = stalled || now < guardHoldUntil;
        protectedFlight = !holdGuard && AirCorridor.active(was, u.vel.horizontalDistanceSqr(),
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
        if (brain!=null && (brain.isRemoved() || brain.getLevel()!=l || !CampaignChunks.loaded(l,brain.getBlockPos()))) {
            brain=null;
            nextReference=now;
        }
        if (now >= nextReference || reference != null && !CampaignChunks.loaded(l,reference)) {
            reference = TaovAirFlightBridge.flightBlock(l, ship);
            if (reference==null) {
                var box = VsPhysics.localBounds(ship);
                if (box!=null) reference=BlockPos.containing(box.getCenter());
            }
            if (reference != null && !CampaignChunks.loaded(l,reference)) reference=null;
            nextReference = now + (reference == null ? 5 : 40);
            if (reference!=null && brain==null) {
                ExistingBlockEntities.forEach(l,reference,32,24,32,be -> {
                    if (brain==null && !be.isRemoved() && (be instanceof BvrAirBrainBlockEntity
                            || be instanceof FighterAirBrainBlockEntity)
                            && VsPhysics.shipId(VsPhysics.shipAt(l,be.getBlockPos()))==id) brain=be;
                });
                if (brain!=null) BvrAirGhost.detachCampaign(l,id);
            }
        }
        if (DsAirPilotClaim.driven(id,now)) return;
        if (brain instanceof BvrAirBrainBlockEntity bvr) {
            BvrAirBrainBlockEntity.drive(l,bvr.getBlockPos(),bvr,ship,id);
        } else if (brain instanceof FighterAirBrainBlockEntity fighter) {
            FighterAirBrainBlockEntity.drive(l,fighter.getBlockPos(),fighter,ship,id);
        } else if (reference != null) {
            BvrAirGhost.driveCampaign(l, reference, ship, id);
        }
        if (!pilotReported && DsAirPilotClaim.driven(id,now)) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Flight85] fighter {} scheduled by campaign ({})",
                    id,brain==null ? "virtual pilot" : brain.getClass().getSimpleName());
            pilotReported=true;
        }
    }
}
