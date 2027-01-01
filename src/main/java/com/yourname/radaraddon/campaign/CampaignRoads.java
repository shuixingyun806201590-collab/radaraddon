package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.road.RoadArea;
import com.yourname.radaraddon.campaign.road.RoadCenterline;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadMask;
import com.yourname.radaraddon.campaign.road.RoadMetrics;
import com.yourname.radaraddon.campaign.road.RoadParams;
import com.yourname.radaraddon.campaign.road.RoadPlanner;
import com.yourname.radaraddon.campaign.road.RoadPlanGuard;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import com.yourname.radaraddon.campaign.road.RoadVerifier;
import com.yourname.radaraddon.campaign.road.RoadVertex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * RD-1 control-zone road network (user 10-29): every 100 ticks each zone's vertex set (nodes incl. depots, captured sites,
 * the zone gate on the player side) is compared with the saved plan; a change starts one planning job (reviewed snapshots or saved
 * heightmaps on a worker). Finished plans are laid by CampaignRoadBuilder with the {@code road_blocks_tick}
 * budget in loaded chunks only. Config {@code roads}=0 stops both. State is per server; cleared on stop/unload.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class CampaignRoads {
    static final int ZONES = 4, GATE_ID = 200, SITE_ID = 1000, GATE_INSET = 48;
    static final long RETRY_TICKS = 20 * 60 * 10, PLAN_CHECK = 100;
    /**
     * RD-2 watchdog: progress log each minute; warning after STALL_MS without a probe or A* expansion (with the worker's stack);
     * warning past SOFT_BUDGET_MS (full-size zones model 80–235 s of worker time at the measured 2.5 ms per noise column);
     * failure past HARD_TIMEOUT_MS (→ failed branch, retry in RETRY_TICKS); a worker that ignores the interrupt is abandoned 30 s later.
     */
    static final long STALL_MS = 60_000, SOFT_BUDGET_MS = 300_000, HARD_TIMEOUT_MS = 20 * 60_000;
    static final RoadParams PARAMS = new RoadParams();
    private static final CampaignRoadBuilder[] BUILDERS = new CampaignRoadBuilder[ZONES];
    private static final CampaignRoadJournal[] JOURNALS = new CampaignRoadJournal[ZONES];
    private static final int[] HEIGHT_WAITS = new int[ZONES];
    private static final long[] RETRY_AT = new long[ZONES];
    private static final boolean[] UNDO = new boolean[ZONES];
    private static final boolean[] REPLAN_REQUIRED = new boolean[ZONES];
    /** RD-3: a plan made by this planner is in place (a rebuild's teardown waits for it, never restores the old roads without a new plan). */
    private static final boolean[] FRESH_PLAN = new boolean[ZONES];
    // Several bases can finish in quick succession. After invalidation wait for
    // an unchanged snapshot before spending another zone's worth of probes.
    private static final RoadPlanGuard[] PENDING = new RoadPlanGuard[ZONES];
    /**
     * RD-3 (user 10-30: roads broke at villages; "go round it like a ring road"): where a section stopped at a kept block (a village
     * house, a player's build), a no-go circle of OBSTACLE_R; once none has been added for OBSTACLE_WAIT ticks the zone is re-planned
     * round them (at most OBSTACLE_REPLANS times a session). Not saved: the plan made round them stays, so nothing is lost on restart.
     */
    static final double OBSTACLE_R = 40;
    static final long OBSTACLE_WAIT = 600;
    static final int OBSTACLE_REPLANS = 3, OBSTACLES_MAX = 128;
    @SuppressWarnings("unchecked")
    private static final List<double[]>[] OBSTACLES = new List[ZONES];
    private static final long[] OBSTACLE_AT = new long[ZONES];
    private static final int[] OBSTACLE_REPLANNED = new int[ZONES];
    static {
        for (int z = 0; z < ZONES; z++) OBSTACLES[z] = new ArrayList<>();
    }

    /** A kept block becomes a routing obstacle. Near a vertex it expands access aprons/local avoidance, never seals the target. */
    static void obstacle(ServerLevel l, int zone, int x, int z) {
        if(CampaignTrunkRoads.active()) return;
        if (zone < 0 || zone >= ZONES) return;   // RD-5 test road (CampaignRoadTest): no re-plan
        if (OBSTACLES[zone].size() >= OBSTACLES_MAX || OBSTACLE_REPLANNED[zone] >= OBSTACLE_REPLANS) return;
        RoadGraph g = CampaignRoadData.get(l).graphs[zone];
        boolean nearNode = false;
        if (g != null) for (RoadVertex v : g.vertices) if (Math.hypot(v.x - x, v.z - z) < 96) nearNode = true;
        double radius = nearNode ? 26 : OBSTACLE_R;
        for (double[] o : OBSTACLES[zone]) if (Math.hypot(o[0] - x, o[1] - z) < Math.min(o[2], radius)) return;
        OBSTACLES[zone].add(new double[]{x, z, radius, nearNode ? 1 : 0});
        OBSTACLE_AT[zone] = l.getGameTime();
        RadarAddonMod.LOGGER.info("Campaign roads: zone {} will route round a building at {},{} ({} so far)", zone, x, z, OBSTACLES[zone].size());
    }
    /** RD-4: a kept block found by the virtual run: a no-go circle for the next plan, without the build-time detour timer. */
    static void obstacleVirtual(ServerLevel l, int zone, int x, int z) {
        if(CampaignTrunkRoads.active()) return;
        if (OBSTACLES[zone].size() >= OBSTACLES_MAX) return;
        RoadGraph g = CampaignRoadData.get(l).graphs[zone];
        boolean nearNode = false;
        if (g != null) for (RoadVertex v : g.vertices) if (Math.hypot(v.x - x, v.z - z) < 96) nearNode = true;
        double radius = nearNode ? 26 : OBSTACLE_R;
        for (double[] o : OBSTACLES[zone]) if (Math.hypot(o[0] - x, o[1] - z) < Math.min(o[2], radius) / 2) { o[2] += 12; return; } // same place again: widen it
        OBSTACLES[zone].add(new double[]{x, z, radius, nearNode ? 1 : 0});
    }

    private static CampaignRoadJob job;
    private static java.util.concurrent.CompletableFuture<CampaignTrunkRoads> preparing;
    private static boolean indexed;

    private static boolean indexing(ServerLevel l,CampaignSavedData d,CampaignRoadData rd,long now) {
        if(preparing!=null) {
            if(!preparing.isDone())return true;
            try {
                var ready=preparing.join();
                builder(0).releasePrepared();
                BUILDERS[0]=ready.builder;
                rd.put(0,ready.graph);
                CampaignRoadVerify.reset(l,0,ready.graph);
                REPLAN_REQUIRED[0]=false;
                indexed=true;
            } catch(java.util.concurrent.CompletionException ex) {
                RETRY_AT[0]=now+1200;
                RadarAddonMod.LOGGER.warn("大陆道路导入失败，稍后重试",ex.getCause());
            } finally { preparing=null; }
        }
        if(now>=RETRY_AT[0] && (!indexed || now%PLAN_CHECK==0) && !UNDO[0] && rd.build[0]) {
            var vs=vertices(l,d,0);
            if(!indexed || rd.graphs[0]==null || rd.graphs[0].signature!=RoadGraph.signature(vs)) {
                preparing=CampaignTrunkRoads.prepare(l,d,rd.graphs[0],vs);
                return true;
            }
        }
        return !indexed && rd.build[0] && !UNDO[0];
    }
    private static com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot memoWorld;
    private static com.yourname.radaraddon.campaign.road.RoadColumnMemo memo;
    private static final boolean SPARE_CPU = Runtime.getRuntime().availableProcessors() >= 6;
    private static boolean loaded;
    private static int nextZone;
    private static long lastTickNanos;

    private CampaignRoads() {}

    static boolean enabled(ServerLevel l, CampaignSavedData d) {
        return CampaignProtection.active(l) && d.initialized && d.config.get("roads") > 0;
    }

    static CampaignRoadBuilder builder(int zone) {
        if (BUILDERS[zone] == null) BUILDERS[zone] = new CampaignRoadBuilder(zone, PARAMS);
        return BUILDERS[zone];
    }

    /** Do not create a builder, read the journal or plan roads to answer a chunk load. */
    static boolean builtChunk(int x, int z) {
        for (CampaignRoadBuilder b : BUILDERS)
            if (b != null && (b.built.chunkHasRoad(x,z) || b.chart.chunkHasRoad(x,z))) return true;
        return false;
    }

    static boolean awaitingRoadIndex() { return preparing != null; }

    static CampaignRoadJournal journal(ServerLevel l, int zone) {
        if (JOURNALS[zone] == null) JOURNALS[zone] = new CampaignRoadJournal(zone);
        JOURNALS[zone].load(l);
        return JOURNALS[zone];
    }

    private static void ensureLoaded(ServerLevel l, CampaignRoadData rd) {
        if (loaded) return;
        loaded = true;
        for (int z = 0; z < ZONES; z++) {
            builder(z).reset(rd.graphs[z]);
            CampaignRoadVerify.reset(l,z,rd.graphs[z]);
            // RD-9 (user 11-03 "把已建好的路接缝补半砖也做了"): roads built before RD-8 lay their seams again, once per world
            if (!CampaignRoadSeamPass.done(l.getServer(), z)) {
                int n = builder(z).sweepSeams(rd.graphs[z]);
                CampaignRoadSeamPass.started(z);
                if (n > 0) RadarAddonMod.LOGGER.info("Campaign roads: zone {} one-time seam pass, {} sections near junctions queued", z, n);
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!CampaignProtection.active(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!d.initialized || d.regions.size() != d.zoneCount()) return;   // ZONE-1: one zone in a single-zone campaign
        long t0 = System.nanoTime();
        CampaignRoadData rd = CampaignRoadData.get(l);
        long now = l.getGameTime();
        boolean nativeRoads=CampaignTrunkRoads.active();
        if (!nativeRoads) ensureLoaded(l, rd);
        else if (indexing(l,d,rd,now)) return;
        boolean on = d.config.get("roads") > 0;
        // Cancel any pending column as well. Never publish a partial plan after disable.
        if (!on && job != null) {
            job.cancel();
            REPLAN_REQUIRED[job.zone] = true;
            job = null;
        }
        // planning job
        if (job != null) {
            if (!job.done() && now % 20 == 0) {
                job.spareCore = d.zoneCount() == 1 && SPARE_CPU && l.getServer().getAverageTickTime() < 32
                        && com.yourname.radaraddon.world.FlightFramePressure.recent(System.nanoTime()) == 0;
                if (d.zoneCount() == 1 && !job.superseded && now % PLAN_CHECK == 0 && !matches(l, d, job)) {
                    job.cancel();
                    REPLAN_REQUIRED[job.zone] = true;
                    FRESH_PLAN[job.zone] = false;
                }
            }
            if (job.needsServer()) job.serve();
            if (!job.done() && !job.superseded && !job.previewLive && (rd.graphs[job.zone] == null || rd.graphs[job.zone].signature == 0L)) {
                RoadGraph early = job.planner.firstRoad();
                if (early != null && !matches(l, d, job)) {
                    job.cancel();
                    REPLAN_REQUIRED[job.zone] = true;
                    FRESH_PLAN[job.zone] = false;
                } else if (early != null && !UNDO[job.zone]) {
                    job.previewLive = true;
                    install(l, rd, job, early);
                    for (RoadEdge road : early.edges) if (road.usable()) job.retained.add(road.id);
                    RadarAddonMod.LOGGER.info("Campaign roads: first trunk available in zone {} after {} ms; remaining network planning", job.zone, job.elapsedMs());
                }
            }
            if (now % 20 == 0 && !job.done()) job.watch();
            // Finish the section before replacing its builder, but never wait on paused/unloaded work indefinitely.
            if (job.done() && (!job.previewLive || job.superseded || !builder(job.zone).writingSection()
                    || ++job.publishWait >= 20)) finishJob(l, rd);
        } else if (!nativeRoads && on && now % 20 == 0 && obstacleDue(now) >= 0) {
            int zone = obstacleDue(now);
            OBSTACLE_AT[zone] = 0;
            OBSTACLE_REPLANNED[zone]++;
            List<RoadVertex> vs = vertices(l, d, zone);
            if (vs.size() >= 2 && !UNDO[zone]) detour(l, d, rd, zone, vs, "route round " + OBSTACLES[zone].size() + " buildings");
        } else if (!nativeRoads && on && now % PLAN_CHECK == 0) {
            int zone = nextZone % d.zoneCount();
            nextZone = (zone + 1) % d.zoneCount();
            if (now >= RETRY_AT[zone] && !UNDO[zone]) {
                List<RoadVertex> vs = vertices(l, d, zone);
                RoadGraph g = rd.graphs[zone];
                boolean older = g != null && vs.size() >= 2 && RoadGraph.older(g.signature, vs);
                // RD-4 (user 11-02: built roads must not change): a planner upgrade or a changed component snapshot re-plans only the
                // edges not started yet (nothing of them stands in the world); started edges stay as they are. No automatic rebuild.
                if (REPLAN_REQUIRED[zone] && vs.size() >= 2) {
                    var roots = area(l, d, zone).nodeObstacles.toArray(new double[0][]);
                    if (PENDING[zone] != null && PENDING[zone].accepts(vs, roots)) {
                        refresh(l, d, rd, zone, vs, "fixed component snapshot changed");
                    } else {
                        PENDING[zone] = new RoadPlanGuard(vs, roots);
                        RETRY_AT[zone] = now + 3 * PLAN_CHECK;
                    }
                }
                else if (older) refresh(l, d, rd, zone, vs, "planner upgraded");
                else if (vs.size() >= 2 && (g == null || g.signature != RoadGraph.signature(vs))) start(l, d, rd, zone, vs, "vertex set changed");
            }
        }
        // RD-4: one section a tick is generated virtually on the real ground before its edge may be built
        // RD-5: verification runs while another zone plans (it waited for all four, ~10 min, before anything was built)
        if (on && !l.players().isEmpty()) {
            boolean local=false;
            for(int z=0;z<d.zoneCount();z++){
                if(!rd.build[z]||UNDO[z]||REPLAN_REQUIRED[z]||rd.graphs[z]==null)continue;
                local|=builder(z).selectLocal(l,d,rd.graphs[z]);
            }
            // Verification shares a single lease queue across all zones. A paused verifier
            // must not retain the active footprint while the road behind it is waiting.
            if(local){
                for(int z=0;z<d.zoneCount();z++)CampaignRoadVerify.yieldLocal(l,z);
            }else CampaignRoadVerify.tick(l,d,rd,now);
        }
        // RD-3 round 9: craters in the roads get a road crew, then a repair
        if (on && now % 20 == 0) CampaignRoadCraters.tick(l, rd, now);
        // RD-11: earth the roads laid on bamboo, sugar cane and cactus (the ground probe took their tops for the ground) taken away
        if (now % 2 == 0) CampaignRoadPlantFix.tick(l, now);
        // undo, then construction
        int budget = (int) Math.max(1, d.config.get("road_blocks_tick"));
        for (int z = 0; z < ZONES; z++) {
            if (UNDO[z]) {
                CampaignRoadJournal j = journal(l, z);
                budget -= j.undo(l, budget);
                if (j.size() == 0) { UNDO[z] = false; rd.put(z, null); builder(z).reset(null); RadarAddonMod.LOGGER.info("Campaign roads of zone {} removed", z); }
                if (budget <= 0) break;
            }
        }
        if (on && budget > 0 && !l.players().isEmpty()) {
            // Only new construction may borrow idle capacity. Keep undo and teardown bounded.
            int regular = budget;
            if (budget == 160 && d.zoneCount() == 1 && d.config.get("road_blocks_tick") == 160)
                budget = MainlandBudget.roadBlocks(budget, CampaignConstruction.spareConstruction(l));
            int extra = budget - regular;
            CampaignRoadGround ground = null;
            for (int k = 0; k < d.zoneCount() && budget > 0; k++) {
                int z = (int) ((now + k) % d.zoneCount());
                if (!rd.build[z] || UNDO[z] || REPLAN_REQUIRED[z] || rd.graphs[z] == null) continue;
                CampaignRoadBuilder b = builder(z);
                if (!nativeRoads) CampaignRoadSeamPass.check(l.getServer(), z, b);   // RD-9: the one-time pass is recorded once laid
                if(CampaignConstruction.hasBudget(l) && (now&1)==0){
                    budget-=b.clearOldBranches(l,rd.graphs[z],journal(l,z),Math.min(4,budget));
                }
                if (b.idle() || budget<=0) continue;
                if (ground == null) ground = new CampaignRoadGround(l);
                boolean[] dirty = {false};
                final int zone = z;
                budget -= b.tick(l, rd.graphs[z], journal(l, z), ground, budget, dirty, edge -> retained(zone,edge.id) && CampaignRoadVerify.allowed(zone, edge));
                if (dirty[0]) rd.setDirty();
            }
            budget = Math.max(0, budget - extra);
            // RD-3 rebuild: what the old plan placed and the new one did not rewrite goes back to what it was, chunk by chunk once the
            // builder has nothing left to do there
            for (int z = 0; z < ZONES && budget > 0; z++) {
                CampaignRoadJournal j = JOURNALS[z];
                if (j == null || j.stale.isEmpty() || UNDO[z] || !FRESH_PLAN[z] || (job != null && job.zone == z) || rd.graphs[z] == null) continue;
                CampaignRoadBuilder b = builder(z);
                b.refreshBusy(rd.graphs[z]);
                budget -= j.teardown(l, budget, b::busy);
                if (j.stale.isEmpty()) RadarAddonMod.LOGGER.info("Campaign roads: zone {} rebuild finished (old road blocks cleared)", z);
            }
        }
        lastTickNanos = System.nanoTime() - t0;
    }

    /** Vertices of a zone: its live nodes (depots included), captured sites, and the gate on the control-zone border nearest spawn. */
    static List<RoadVertex> vertices(ServerLevel l, CampaignSavedData d, int zone) {
        List<RoadVertex> out = new ArrayList<>();
        if (zone < 0 || zone >= d.regions.size()) return out;   // ZONE-1: zones 1..3 do not exist in a single-zone campaign
        for (CampaignNode n : d.nodes.values()) {
            if (n.zone != zone || n.disabled || n.nuked || !Double.isFinite(n.pos.lengthSqr())) continue; // PAC / RADAR / STRIKE / COASTAL / DEPOT all get a road
            out.add(new RoadVertex(n.id, (int) Math.floor(n.pos.x), (int) Math.floor(n.pos.z), n.depot() ? RoadVertex.DEPOT : RoadVertex.NODE));
        }
        for (CampaignSite s : d.sites)
            if (s.zone == zone && s.state == CampaignSite.CAPTURED && d.nodes.values().stream().noneMatch(n -> n.id == s.node && !n.disabled))
                out.add(new RoadVertex(SITE_ID + s.id, (int) Math.floor(s.pos.x), (int) Math.floor(s.pos.z), RoadVertex.SITE));
        if (out.isEmpty() && !CampaignTrunkRoads.active()) return out;
        // CITY-2: the zone's cities, once sited (cities on); CITY-31: up to PER_ZONE of them (places zone, zone + 4, ...), a city with its
        // own way in a vertex at that way in (the roads are built up to it, CampaignCityData.own)
        CampaignCityData cities = CampaignCityData.get(l);
        if (CampaignCities.enabled(d))
            for (int s = zone; s < CampaignCityData.SLOTS; s += ZONES)
                if (cities.vertex(s)) out.add(new RoadVertex(CampaignCities.CITY_ID + s, cities.own[s] ? cities.ex[s] : cities.x[s], cities.own[s] ? cities.ez[s] : cities.z[s], RoadVertex.CITY));
        CampaignRegion r = d.regions.get(zone);
        var spawn = l.getSharedSpawnPos();
        double best = Double.MAX_VALUE, gx = 0, gz = 0, cx = 0, cz = 0;
        for (int i = 0; i < 12; i++) { cx += r.x[i] / 12; cz += r.z[i] / 12; }
        for (int i = 0, j = 11; i < 12; j = i++) {
            double ax = r.x[j], az = r.z[j], bx = r.x[i], bz = r.z[i], dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
            double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((spawn.getX() - ax) * dx + (spawn.getZ() - az) * dz) / l2));
            double px = ax + t * dx, pz = az + t * dz, dist = Math.hypot(px - spawn.getX(), pz - spawn.getZ());
            if (dist < best) { best = dist; gx = px; gz = pz; }
        }
        double in = Math.hypot(cx - gx, cz - gz);
        if (in > 1) { gx += (cx - gx) / in * GATE_INSET; gz += (cz - gz) / in * GATE_INSET; }
        out.add(new RoadVertex(GATE_ID + zone, (int) Math.floor(gx), (int) Math.floor(gz), RoadVertex.GATE));
        return out;
    }

    static RoadArea area(ServerLevel l, CampaignSavedData d, int zone) {
        CampaignRegion r = d.regions.get(zone);
        RoadArea a = new RoadArea(r.x, r.z, 96);
        // CITY-2: a sited city is a fixed footprint: its road stops at the city edge (the vertex apron grows to the disc), every
        // other road goes round it
        CampaignCityData cities = CampaignCityData.get(l);
        if (CampaignCities.enabled(d))
            for (int s = zone; s < CampaignCityData.SLOTS; s += ZONES) {
                if (!cities.vertex(s)) continue;
                a.nodeObstacles.add(new double[]{cities.x[s], cities.z[s], cities.radius[s] + 4});
                // CITY-31: the gate at a city's own way in: no apron there, the road is built right up to it; RD-12 (user 11-09 "和城市衔
                // 接的路会上下断开"): at the level its main street begins at (ey: the street's ground, the road's first free block over it)
                if (cities.own[s]) a.nodeObstacles.add(new double[]{cities.ex[s], cities.ez[s], 0, com.yourname.radaraddon.campaign.road.RoadNodeAccess.GATE, cities.ey[s] + 1});
            }
        for (var h : r.exclusions) a.circle(h.x, h.z, h.y);
        for (var ruin : d.ruins) a.circle(ruin.x, ruin.z, ruin.y);
        for (double[] o : OBSTACLES[zone]) {
            if (o.length > 3 && o[3] == 1) a.nodeObstacles.add(o);
            else a.circle(o[0], o[1], o[2]);
        } // RD-3: villages / buildings a section stopped at
        // Capture SavedData only on the server thread. In particular, a legacy radar at the vertex must not seal the
        // global A* destination inside an exclusion circle. Approach aprons and local branches both keep every installed fixed root clear.
        double padClearance = Math.ceil(Math.sqrt(2) * 14) + PARAMS.halfWidth + PARAMS.shoulders() + 2;
        for (CampaignUnit u : d.units.values()) {
            CampaignNode n = d.nodes.get(u.node);
            if (n == null || n.zone != zone || n.disabled || n.nuked || u.kind.mobile() || u.retired) continue;
            BlockPos root = BlockPos.containing(u.pos);
            if (u.id.equals(n.blocks.get(root))) a.nodeObstacles.add(new double[]{root.getX(), root.getZ(), padClearance});
        }
        return a;
    }

    /** Starts the zone's planning job (one at a time). Returns a status line for the command. */
    static String start(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, int zone, List<RoadVertex> vs, String why) {
        return start(l, d, rd, zone, vs, why, false);
    }

    /** {@code fresh}: plan every pair again (RD-3 rebuild / planner upgrade) instead of keeping the edges of the saved plan. */
    static String start(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, int zone, List<RoadVertex> vs, String why, boolean fresh) {
        return start(l, d, rd, zone, vs, why, fresh || rd.graphs[zone]==null ? null : rd.graphs[zone].copy());
    }

    /**
     * RD-3 round 11 (log 10-31: every detour re-planned its zone from scratch and marked all its road blocks stale, 30 000 to
     * 200 000 at a time; routes planned again over ground the old road had cut and filled came out different, so roads already
     * built went back to terrain and were built again elsewhere): a detour keeps every edge that passes no obstacle as built and
     * plans again only the edges that do. Only the old blocks along those edges, away from the kept ones, are left to the new
     * build or restored. A plan from another planner or for other vertices still goes through rebuild.
     */
    static void detour(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, int zone, List<RoadVertex> vs, String why) {
        if(CampaignTrunkRoads.active()) return;
        RoadGraph g = rd.graphs[zone];
        // round 13 (log: a node moved, then the detour rebuilt the zone from scratch, 104 849 blocks): a changed vertex set is planned
        // incrementally like any vertex change (edges to the moved node are retired by the planner); only a planner upgrade is fresh
        if (g == null || RoadGraph.older(g.signature, vs)) { refresh(l, d, rd, zone, vs, why); return; }
        RoadGraph previous = g.copy();
        int reach = PARAMS.halfWidth + 4 + Math.max(PARAMS.verge + Math.max(PARAMS.cutWiden + PARAMS.batterCols(), PARAMS.treeReach), PARAMS.treeReach + 1);
        RoadMask dropped = new RoadMask(), kept = new RoadMask();
        int n = 0;
        for (RoadEdge e : previous.edges) {
            if (!e.usable()) continue;
            RoadLine line = RoadCenterline.build(e, PARAMS);
            boolean hit = false;
            for (int i = 0; i < line.n && !hit; i++)
                for (double[] o : OBSTACLES[zone]) if (Math.hypot(line.x[i] - o[0], line.z[i] - o[1]) < o[2] + PARAMS.halfWidth + PARAMS.shoulders()) { hit = true; break; }
            // RD-4: a started edge is the player's road now: it stays (the section that met the building just stops there)
            if (hit && RoadVerifier.started(e) && !PARAMS.mut(RoadParams.MUT_RETIRE_STARTED)) hit = false;
            RoadMask m = hit ? dropped : kept;
            for (int i = 0; i < line.n; i++) if (RoadKind.built(line.kind[i])) m.disc(line.x[i], line.z[i], reach);
            if (hit) { e.state = RoadEdge.RETIRED; n++; }   // its pair is planned again round the obstacles; nothing of it was built
        }
        if (n == 0) return;
        CampaignRoadJournal j = journal(l, zone);
        UNDO[zone] = false;
        FRESH_PLAN[zone] = false;
        rd.build[zone] = true;
        rd.setDirty();
        String started = start(l, d, rd, zone, vs, why, previous);
        RadarAddonMod.LOGGER.info("Campaign roads: zone {} detour ({}): {} of {} unstarted edges planned again, nothing torn down; {}", zone, why, n, g.usableEdges(), started);
    }

    /**
     * RD-4: the edges that failed their virtual run (none of them started) are planned again round the kept blocks found; started
     * and verified edges stay. Nothing in the world changes.
     */
    static void virtualDetour(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, int zone, java.util.Set<Integer> failed, String why) {
        if(CampaignTrunkRoads.active()) return;
        RoadGraph g = rd.graphs[zone];
        List<RoadVertex> vs = vertices(l, d, zone);
        if (g == null || vs.size() < 2 || job != null) return;
        RoadGraph previous = g.copy();
        int n = RoadVerifier.retireUnstarted(previous, failed, PARAMS);
        if (n == 0) return;
        String started = start(l, d, rd, zone, vs, why, previous);
        RadarAddonMod.LOGGER.info("Campaign roads: zone {} virtual detour ({}): {} unbuilt edges planned again round {} kept places; {}", zone, why, n, OBSTACLES[zone].size(), started);
    }

    /** RD-4: planner upgrade / changed component snapshot: every unstarted edge is planned again, started ones stay. */
    static void refresh(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, int zone, List<RoadVertex> vs, String why) {
        if(CampaignTrunkRoads.active()) return;
        if (job != null) return;
        RoadGraph g = rd.graphs[zone];
        RoadGraph previous = g == null ? null : g.copy();
        int n = previous == null ? 0 : RoadVerifier.retireUnstarted(previous, null, PARAMS);
        REPLAN_REQUIRED[zone] = false;
        String started = start(l, d, rd, zone, vs, why, previous);
        RadarAddonMod.LOGGER.info("Campaign roads: zone {} re-plan ({}): {} unstarted edges planned again, started roads kept as built; {}", zone, why, n, started);
    }

    static String start(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, int zone, List<RoadVertex> vs, String why, RoadGraph previous) {
        if (job != null) return "已有规划任务在跑：区 " + job.zone + " " + job.progress();
        if(CampaignTrunkRoads.active()) {
            indexed=false;
            return "主干路由地形提供，仅更新城市与据点接驳。";
        }
        RoadArea area = area(l, d, zone);
        long startedAt = l.getGameTime();
        CampaignRoadJob[] made = new CampaignRoadJob[1];
        Thread worker = new Thread(() -> made[0].run(), "radaraddon-campaign-roads");
        worker.setDaemon(true);
        // RD-1 used MIN_PRIORITY (Windows THREAD_PRIORITY_LOWEST: starved while chunk generation saturates the cores). One thread
        // at normal priority takes at most one core; status shows its CPU share so starvation is visible either way.
        worker.setPriority(Thread.NORM_PRIORITY);
        var source=CampaignRoadSource.capture(l,area,worker);
        var noise=source.noise();
        RoadTerrain terrain=source.terrain();
        RoadParams planning = PARAMS.copy();
        planning.v9Bridges = CampaignTrunkRoads.active();
        planning.cachedRouting=true;
        planning.routeSeaLevel=l.getSeaLevel();
        if (noise != null && d.zoneCount() == 1) planning.continental();
        RoadPlanner planner = new RoadPlanner(vs, previous, terrain, planning);
        made[0] = new CampaignRoadJob(zone, planner, worker, source, startedAt, new RoadPlanGuard(vs, area.nodeObstacles.toArray(new double[0][])));
        if (d.zoneCount() == 1) {
            planner.shortBatches();
            if (rd.graphs[zone] == null || (rd.graphs[zone].signature == 0L && previous != null && previous.usableEdges() == 0))
                planner.requestFirstRoad();
            if (noise != null && noise.snapshot() != null && noise.snapshot().isCurrent()) {
                noise.reuse(memoWorld == noise.snapshot() ? memo : null);
                memo = null;
                memoWorld = null;
                made[0].noise = noise;
            }
        }
        if(previous!=null)for(RoadEdge e:previous.edges)if(e.usable())made[0].retained.add(e.id);
        PENDING[zone] = null;
        job = made[0];
        if (HEIGHT_WAITS[zone] == 0) RadarAddonMod.LOGGER.info("Campaign roads: planning zone {} ({} vertices, {}, {})", zone, vs.size(), source.mode(), why);
        worker.start();
        return "区 " + zone + " 开始规划：" + vs.size() + " 个节点，" + source.mode() + "（" + why + "）";
    }

    static boolean retained(int zone,int edge){
        return job==null || job.zone!=zone || job.retained.contains(edge);
    }

    private static boolean matches(ServerLevel l, CampaignSavedData data, CampaignRoadJob j) {
        return j.guard.accepts(vertices(l, data, j.zone), area(l, data, j.zone).nodeObstacles.toArray(new double[0][]));
    }

    private static void finishJob(ServerLevel l, CampaignRoadData rd) {
        CampaignRoadJob j = job;
        job = null;
        if (j.failed()) {
            int waits = HEIGHT_WAITS[j.zone] = j.waitingForHeightmap() ? Math.min(3, HEIGHT_WAITS[j.zone] + 1) : 0;
            long delay = waits == 0 ? RETRY_TICKS : CampaignRoadJob.heightRetryTicks(waits);
            RETRY_AT[j.zone] = l.getGameTime() + delay;
            rd.lastRun[j.zone] = j.source.mode()+" failed: " + j.error() + " (" + j.elapsedMs() / 1000 + " s, " + j.probes() + " probes)";
            String message = "Campaign roads: zone {} planning failed ({}); retry in {} ticks";
            if (waits > 1) RadarAddonMod.LOGGER.debug(message, j.zone, j.error(), delay);
            else RadarAddonMod.LOGGER.warn(message, j.zone, j.error(), delay);
            return;
        }
        HEIGHT_WAITS[j.zone] = 0;
        RETRY_AT[j.zone] = 0;
        CampaignSavedData data = CampaignSavedData.get(l);
        if (j.noise != null && j.noise.snapshot().isCurrent()) {
            memoWorld = j.noise.snapshot();
            memo = j.noise.completedMemo();
        }
        if (j.superseded || !j.guard.accepts(vertices(l, data, j.zone), area(l, data, j.zone).nodeObstacles.toArray(new double[0][]))) {
            REPLAN_REQUIRED[j.zone] = true;
            FRESH_PLAN[j.zone] = false;
            RETRY_AT[j.zone] = RoadPlanGuard.retryAt(l.getGameTime());
            rd.lastRun[j.zone] = j.mode()+" discarded stale fixed-component snapshot; fresh replan queued";
            rd.setDirty();
            RadarAddonMod.LOGGER.info("Campaign roads: zone {} component snapshot changed while planning; discarded, fresh retry queued", j.zone);
            return;
        }
        REPLAN_REQUIRED[j.zone] = false;
        RoadGraph g = j.result();
        install(l, rd, j, g);
        FRESH_PLAN[j.zone] = true;
        RoadMetrics m = RoadMetrics.of(g, PARAMS);
        String took = String.format("took %d ticks, %d s, %d probes (%.2f ms/probe)", l.getGameTime() - j.startedAt, j.elapsedMs() / 1000, j.probes(), j.msPerProbe());
        rd.lastRun[j.zone] = j.mode()+" "+m.line()+" "+took;
        RadarAddonMod.LOGGER.info("Campaign roads: zone {} planned: {} {} ({})", j.zone, m.line(), took, j.planner.log().replace('\n', ' '));
    }

    private static void install(ServerLevel l, CampaignRoadData rd, CampaignRoadJob j, RoadGraph g) {
        // The worker planned against a detached graph. Preserve sections completed meanwhile on identical routes.
        RoadGraph old=rd.graphs[j.zone];
        if(old!=null) for(RoadEdge next:g.edges){
            RoadEdge prior=old.edge(next.id);
            if(prior!=null && next.usable() && prior.usable() && RoadVerifier.sameRoute(prior,next)){
                next.done=prior.done.clone();next.blockedSections=prior.blockedSections;
                if(prior.state==RoadEdge.BUILT)next.state=RoadEdge.BUILT;
            }
        }
        rd.put(j.zone, g);
        builder(j.zone).reset(g);
        CampaignRoadVerify.reset(l, j.zone, g);
    }

    /**
     * RD-3 rebuild: plans the zone from scratch with the current planner (sea / tall arch bridges, tunnels, verge, felled trees), keeps
     * building on, and marks every block the old plan placed as stale; the new build takes over what it rewrites, the rest is
     * restored once its chunk has nothing left to build.
     */
    static String rebuild(ServerLevel l, CampaignSavedData d, CampaignRoadData rd, int zone, List<RoadVertex> vs, String why) {
        if (job != null && job.zone != zone) return "已有规划任务在跑：区 " + job.zone + " " + job.progress() + "（等它完再翻新）";
        if (job != null) { job.cancel(); job = null; }
        UNDO[zone] = false;
        FRESH_PLAN[zone] = false;
        if (CampaignTrunkRoads.active()) {
            rd.build[zone] = true;
            rd.setDirty();
            return start(l,d,rd,zone,vs,why,true);
        }
        journal(l, zone).markStale();
        rd.build[zone] = true;
        rd.setDirty();
        String started = start(l, d, rd, zone, vs, why, true);
        RadarAddonMod.LOGGER.info("Campaign roads: zone {} rebuild ({}): {} old road blocks marked; {}", zone, why, journal(l, zone).stale.size(), started);
        return "区 " + zone + " 翻新：按新规划重建（海桥/高拱桥/隧道/拓宽/伐树），旧路 " + journal(l, zone).stale.size() + " 格待新路接管或复原。" + started;
    }

    private static int obstacleDue(long now) {
        for (int z = 0; z < ZONES; z++) if (OBSTACLE_AT[z] > 0 && now - OBSTACLE_AT[z] >= OBSTACLE_WAIT && now >= RETRY_AT[z]) return z;
        return -1;
    }

    /** RD-3: a built bridge deck covers this column (ship chart: look under the deck, CampaignTerrain.underBridge). */
    static boolean bridgeColumn(int x, int z) {
        if(CampaignTrunkRoads.net().bridge(x,z))return true;
        for (CampaignRoadBuilder b : BUILDERS) if (b != null && b.chart.test(x, z)) return true;
        return false;
    }

    /** RD-3: a block at {@code pos} that one of the zones' roads placed and that is still exactly what it placed. */
    /** RD-3 round 9: the zone whose roads placed this block (as it stands now), or -1. */
    static int roadZone(BlockPos pos, BlockState s) {
        long k = pos.asLong();
        int id = Block.getId(s);
        for (int z = 0; z < ZONES; z++) if (JOURNALS[z] != null && JOURNALS[z].placed.get(k) == id) return z;
        return -1;
    }

    /** RD-3 round 9: what a road sign calls a vertex: node type and number, a captured site, or the zone's entrance. */
    static String label(ServerLevel l, int zone, int vertex) {
        if (zone < 0) return vertex == CampaignRoadTest.B_ID ? "测试城镇" : "测试起点";
        if(vertex>=20000)return "主干路口";
        if (vertex >= CampaignCities.CITY_ID) {                       // CITY-31: the town's name once it is known
            int slot = vertex - CampaignCities.CITY_ID;
            CampaignCityData cd = CampaignCityData.get(l);
            String[] who = slot < CampaignCityData.SLOTS ? CampaignCityBuild.who(cd, slot) : null;
            return who != null && !who[0].isEmpty() ? who[0] : (zone + 1) + " 区城镇";
        }
        if (vertex >= SITE_ID) return "据点 #" + (vertex - SITE_ID);
        if (vertex >= GATE_ID) return (zone + 1) + " 区入口";
        CampaignNode n = CampaignSavedData.get(l).nodes.get(vertex);
        String t = n == null ? "" : n.strike() ? "打击" : CampaignFront.typeName(n.type);
        return (t.isEmpty() ? "节点" : t + "节点") + " #" + vertex;
    }

    static boolean placedByRoads(ServerLevel l, BlockPos pos, BlockState s) {
        if(l.dimension()==Level.OVERWORLD && CampaignTrunkRoads.net().reserved(pos.getX(),pos.getZ(),0))return true;
        long k = pos.asLong();
        // round 13 (log 10-31: sections stopped at stone_brick_wall / lantern / stone_bricks at the posts and piers of the road built
        // before): the same block, not the same state. A wall post connects to its lantern and neighbours, a lantern hangs or stands,
        // so the exact state written seldom survives; the old road's own posts were taken for a player's build and routed round.
        for (CampaignRoadJournal j : JOURNALS) {
            if (j == null || !j.placed.containsKey(k)) continue;
            if (Block.stateById(j.placed.get(k)).getBlock() == s.getBlock()) return true;
        }
        CampaignRoadJournal t = CampaignRoadTest.journalIfLoaded();   // RD-5 test road: its own posts are road too
        return t != null && t.placed.containsKey(k) && Block.stateById(t.placed.get(k)).getBlock() == s.getBlock();
    }

    /** /campaign roads undo: tears down the zone's roads (journal restore, budgeted, loaded chunks only) and stops building there. */
    static String undo(ServerLevel l, CampaignRoadData rd, int zone) {
        if (job != null && job.zone == zone) { job.cancel(); job = null; }
        if (zone == 0 && preparing != null) {
            preparing.cancel(false);
            preparing = null;
        }
        indexed = false;
        UNDO[zone] = true;
        rd.build[zone] = false;
        rd.setDirty();
        return "区 " + zone + " 开始拆除：" + journal(l, zone).size() + " 格待复原（只复原路网自己放的、且未被改动的方块；未加载区块等加载后继续），施工已关";
    }

    static String status(ServerLevel l) {
        CampaignRoadData rd = CampaignRoadData.get(l);
        CampaignSavedData d = CampaignSavedData.get(l);
        StringBuilder sb = new StringBuilder("路网 ").append(job != null ? "规划中 区" + job.zone + " " + job.progress() : "空闲").append(" tick=").append(lastTickNanos / 1000).append("µs\n");
        long now = l.getGameTime();
        for (int z = 0; z < d.zoneCount(); z++) {
            RoadGraph g = rd.graphs[z];
            sb.append("区").append(z).append(' ').append(rd.build[z] ? "施工开" : "施工关").append(UNDO[z] ? " 拆除中" : "").append(' ');
            // queue state: does the saved plan match the zone's current vertex set, and when will the scheduler look at it
            String queue = "";
            if (job != null && job.zone == z) queue = job.previewLive ? "首段已开放，继续规划" : "规划中";
            else if (d.initialized && d.regions.size() == d.zoneCount() && z < d.regions.size()) {
                List<RoadVertex> vs = vertices(l, d, z);
                if (vs.size() < 2) queue = "节点不足 2 个，不规划";
                else if (g == null || g.signature != RoadGraph.signature(vs))
                    queue = (g == null ? "待规划" : "节点变了，待重规划") + (RETRY_AT[z] > now ? "（失败后 " + (RETRY_AT[z] - now) / 20 + " s 再试）" : job != null ? "（排队：等区 " + job.zone + " 规划完）" : "（≤" + PLAN_CHECK * d.zoneCount() / 20 + " s 内开始）");
            }
            if (!queue.isEmpty()) sb.append('[').append(queue).append("] ");
            if (g == null) sb.append(job != null && job.zone == z ? "等待首条主路" : "未规划");
            else sb.append(RoadMetrics.of(g, PARAMS).line()).append(' ').append(builder(z).status()).append(' ').append(CampaignRoadVerify.status(z)).append(" 日志").append(JOURNALS[z] == null ? 0 : JOURNALS[z].size()).append("格");
            if (!rd.lastRun[z].isEmpty()) sb.append(" | ").append(rd.lastRun[z]);
            sb.append('\n');
        }
        return sb.append(CampaignLoadedRoads.status()).append('\n').toString();
    }

    static CampaignRoadJob job() { return job; }

    static boolean undoing(int zone) { return UNDO[zone]; }

    @SubscribeEvent
    public static void save(LevelEvent.Save e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        for (CampaignRoadJournal j : JOURNALS) if (j != null) j.save(l.getServer());
        CampaignRoadCraters.save(l.getServer());
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) clear();
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        // CAMP-PERF: the last save's journals are written on their own thread; they are on disk before the server is gone
        if (!CampaignFileWriter.flush()) com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign files: not all written within {} s of the server stopping", CampaignFileWriter.FLUSH_SECONDS);
        clear();
    }

    private static void clear() {
        memoWorld = null;
        memo = null;
        if(preparing!=null)preparing.cancel(false);
        preparing=null;indexed=false;
        CampaignRoadCraters.clear();
        CampaignRoadSeamPass.clear();
        CampaignRoadPlantFix.clear();
        CampaignRoadVerify.clear();
        if (job != null) job.cancel();
        job = null;
        java.util.Arrays.fill(BUILDERS, null);
        java.util.Arrays.fill(JOURNALS, null);
        java.util.Arrays.fill(RETRY_AT, 0);
        java.util.Arrays.fill(HEIGHT_WAITS, 0);
        java.util.Arrays.fill(UNDO, false);
        java.util.Arrays.fill(REPLAN_REQUIRED, false);
        java.util.Arrays.fill(PENDING, null);
        java.util.Arrays.fill(FRESH_PLAN, false);
        for (int z = 0; z < ZONES; z++) OBSTACLES[z].clear();
        java.util.Arrays.fill(OBSTACLE_AT, 0);
        java.util.Arrays.fill(OBSTACLE_REPLANNED, 0);
        loaded = false;
        nextZone = 0;
    }

    /** Edges whose centerlines GV may read (all zones, usable only). */
    static List<RoadEdge> usableEdges(ServerLevel l) {
        List<RoadEdge> out = new ArrayList<>();
        CampaignRoadData rd = CampaignRoadData.get(l);
        for (RoadGraph g : rd.graphs) if (g != null) for (RoadEdge e : g.edges) if (e.usable()) out.add(e);
        return out;
    }
}
