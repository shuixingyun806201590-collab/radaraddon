package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadVerifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.Set;
import java.util.UUID;

/**
 * RD-4 game side of {@link RoadVerifier}: server thread, at most one section a tick over all zones. A section whose chunks are not
 * loaded borrows them with short construction FULL leases (ticket radius 0, renewed while waiting, released as soon as
 * the section is read); the lease system admits at most a few chunks a tick, so this never force-loads a route. When a zone has no
 * edge left to verify and some failed, {@link CampaignRoads#virtualDetour} plans just those (unstarted) edges again round the kept
 * blocks; nothing built is touched. Verdicts are not saved: after a restart unstarted edges are verified once more.
 */
final class CampaignRoadVerify {
    static final int ZONES = CampaignRoadData.ZONES;
    /** A section that cannot get its chunks this long (lease refused near a shipyard, generation stuck) is left for later. */
    static final long WAIT_GIVE_UP = 1200, RETRY_LATER = 20 * 60 * 5;
    /** Virtual re-plans per zone per server run; edges still failing afterwards stay unbuilt (logged). */
    static final int VIRTUAL_REPLANS = 12;
    private static final RoadVerifier[] VERIFIERS = new RoadVerifier[ZONES];
    private static final UUID[] OWNERS = new UUID[ZONES];
    private static final long[] WAIT_SINCE = new long[ZONES], PAUSE_UNTIL = new long[ZONES];
    private static final int[] REPLANS = new int[ZONES];
    private static int next;

    private CampaignRoadVerify() {}

    static RoadVerifier verifier(int zone) {
        if (VERIFIERS[zone] == null) {
            VERIFIERS[zone] = new RoadVerifier(CampaignRoads.PARAMS, zone);
            OWNERS[zone] = UUID.nameUUIDFromBytes(("radaraddon-road-verify-" + zone).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return VERIFIERS[zone];
    }

    /** A new plan for the zone (the verifier keeps verdicts on edges the plan kept unchanged). */
    static void reset(ServerLevel l, int zone, RoadGraph g) {
        verifier(zone).reset(g);
        WAIT_SINCE[zone] = 0;
        if (OWNERS[zone] != null) CampaignConstruction.release(l, OWNERS[zone]);
    }

    static void yieldLocal(ServerLevel level,int zone){
        if(OWNERS[zone]!=null && WAIT_SINCE[zone]!=0)CampaignConstruction.release(level,OWNERS[zone]);
        WAIT_SINCE[zone]=0;
    }

    /** May the builder work on this edge: started already (old saves too), or verified. */
    static boolean allowed(int zone, RoadEdge e) {
        return verifier(zone).allowed(e);
    }

    /** One section of one zone. Called by CampaignRoads.tick when no planning job runs. */
    static void tick(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, long now) {
        if (!CampaignConstruction.turn(l, 0)) return;
        CampaignRoadJob planning = CampaignRoads.job();
        int[] order = order(l, d);
        for (int k = 0; k < d.zoneCount(); k++) {
            int zone = order[k];
            RoadGraph g = rd.graphs[zone];
            if (g == null || !rd.build[zone] || CampaignRoads.undoing(zone) || now < PAUSE_UNTIL[zone]) continue;
            int urgent=CampaignConvoys.priorityEdge(l,zone);
            if (planning != null && planning.zone == zone && (planning.superseded || (!planning.previewLive && urgent<0))) continue;
            RoadVerifier v = verifier(zone);
            if (v.prefer(urgent, id -> settled(d, id))) {
                CampaignConstruction.release(l, OWNERS[zone]);
                WAIT_SINCE[zone] = 0;
            }
            int st = v.step(id -> settled(d, id), near(l), new CampaignRoadGround(l));
            if (st == RoadVerifier.IDLE) {
                Set<Integer> failed = v.failedIds();
                if (!failed.isEmpty() && REPLANS[zone] < VIRTUAL_REPLANS && CampaignRoads.job() == null) {
                    REPLANS[zone]++;
                    CampaignRoads.virtualDetour(l, d, rd, zone, failed, "virtual run blocked (" + REPLANS[zone] + "/" + VIRTUAL_REPLANS + ")");
                    next = (zone + 1) % d.zoneCount();
                    return;
                }
                continue;
            }
            next = (zone + 1) % d.zoneCount();
            if (st == RoadVerifier.WAIT) { lease(l, zone, v, now); return; }
            CampaignConstruction.release(l, OWNERS[zone]);
            WAIT_SINCE[zone] = 0;
            if (st == RoadVerifier.VERIFIED) RadarAddonMod.LOGGER.info("Campaign roads: zone {} verified an edge on the real ground ({} verified)", zone, v.verifiedCount());
            else if (st == RoadVerifier.BLOCKED) {
                CampaignRoads.obstacleVirtual(l, zone, v.keepX, v.keepZ);
                RadarAddonMod.LOGGER.info("Campaign roads: zone {} virtual run blocked, {}; planned again round it before anything is built", zone, v.why);
            }
            return;
        }
    }

    /** RD-5: zones with a player inside first (the roads the player can see get verified, then built, first), then the rotation. */
    static int[] order(ServerLevel l, CampaignSavedData d) {
        int[] out = new int[d.zoneCount()];
        boolean[] used = new boolean[d.zoneCount()];
        int n = 0;
        if (d.regions.size() <= d.zoneCount())   // ZONE-1: one zone or four
            for (ServerPlayer p : l.players()) {
                var q = CampaignIntel.playerPos(p);
                for (int z = 0; z < d.regions.size(); z++) if (!used[z] && d.regions.get(z).contains(q.x, q.z)) { used[z] = true; out[n++] = z; }
            }
        for (int k = 0; k < d.zoneCount(); k++) { int z = (next + k) % d.zoneCount(); if (!used[z]) { used[z] = true; out[n++] = z; } }
        return out;
    }

    private static void lease(ServerLevel l, int zone, RoadVerifier v, long now) {
        if (WAIT_SINCE[zone] == 0) WAIT_SINCE[zone] = now;
        if (now - WAIT_SINCE[zone] > WAIT_GIVE_UP) {   // chunks refused or stuck: leave this zone for a while, try again later
            CampaignConstruction.release(l, OWNERS[zone]);
            WAIT_SINCE[zone] = 0;
            PAUSE_UNTIL[zone] = now + RETRY_LATER;
            RadarAddonMod.LOGGER.info("Campaign roads: zone {} verification waited {} ticks for chunks at edge {} section {}; again in {} ticks", zone, WAIT_GIVE_UP, v.current() == null ? -1 : v.current().id, v.section(), RETRY_LATER);
            return;
        }
        int[] f = v.footprint();
        if (f == null) return;
        CampaignConstruction.prepareRoad(l, OWNERS[zone], f[0], f[1], f[2], f[3]);
    }

    /** A road vertex stands where it will stay: a node laid out on the ground; gates and captured sites always. */
    static boolean settled(CampaignSavedData d, int vertexId) {
        if (vertexId >= CampaignRoads.GATE_ID) return true;
        CampaignNode n = d.nodes.get(vertexId);
        return n != null && n.placed && !n.disabled;
    }

    private static int[][] near(ServerLevel l) {
        int[][] focus = CampaignConstruction.focusPoints(l);
        int[][] out = new int[l.players().size()+focus.length][];
        System.arraycopy(focus,0,out,0,focus.length);
        int i = focus.length;
        for (ServerPlayer p : l.players()) { var q = CampaignIntel.playerPos(p); out[i++] = new int[]{(int) q.x, (int) q.z}; }
        return out;
    }

    static String status(int zone) {
        RoadVerifier v = verifier(zone);
        return "verified=" + v.verifiedCount() + " failed=" + v.failedIds().size() + (v.current() != null ? " checking e" + v.current().id + "#" + v.section() : "") + " virtualReplans=" + REPLANS[zone];
    }

    static void clear() {
        for (int z = 0; z < ZONES; z++) { VERIFIERS[z] = null; OWNERS[z] = null; WAIT_SINCE[z] = 0; PAUSE_UNTIL[z] = 0; REPLANS[z] = 0; }
        next = 0;
    }
}
