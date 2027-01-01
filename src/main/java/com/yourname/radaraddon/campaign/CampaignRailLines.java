package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.city.CityRailLine;
import com.yourname.radaraddon.campaign.city.CityStation;
import com.yourname.radaraddon.campaign.city.CityTerrain;
import com.yourname.radaraddon.campaign.rail.RailBuild;
import com.yourname.radaraddon.campaign.rail.RailGeom;
import com.yourname.radaraddon.campaign.rail.RailParams;
import com.yourname.radaraddon.campaign.rail.RailPlanner;
import com.yourname.radaraddon.campaign.rail.RailTerrain;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * RAIL-2 part B (user 11-05 "还要包括对路和铁路的升级 其我们做首都的技术和思想得运用在路和铁路上 比如说主动修改地形等等"): railway lines
 * between the campaign's towns, with {@code rails 1} (on by default since 11-06; cities on too). Each town that stands (BUILT) with a station
 * gets a line to the nearest unconnected network within LINE_MAX. A line is planned on the planner's thread from the
 * generator's heights (RailPlanner.link: from one station's outer end into the other's, the RAIL-1 earthworks), run virtually against
 * the real blocks a batch of chunks at a time (someone's block: its column kept out and planned again, up to MAX_ATTEMPTS), then
 * frozen (its route saved: the plan is rebuilt from it the same every time) and built like a town's plan (CampaignCityWork: loaded
 * chunks nearest the players first, journaled, its Create curves once both ends stand) - {@code rail_blocks_tick} blocks a tick.
 * One line in hand at a time. Inside a town only the track: the town stands there.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignRailLines {
    /** How far apart two towns a line joins at most; how often the lines are looked at; how many lines at most. */
    static final int LINE_MAX = 24000, EVERY = 40, MAX_LINES = 48;
    static final int MAX_ATTEMPTS = 3, VERIFY_PER_TICK = 6000, BATCH = 1;
    /**
     * The route keeps TOWN_MARGIN off a town's disc but along a station's corridor (CORRIDOR across, CORRIDOR_OUT out from its
     * outer end, which is 2 past the rim); the line's earthworks keep TOWN_KEEP off it (the town writes its station's track out to
     * 3 past the rim).
     */
    static final int TOWN_MARGIN = 6, TOWN_KEEP = 3, CORRIDOR = 4, CORRIDOR_OUT = 48;
    static final long TICK_NANOS = 2_000_000L;

    private CampaignRailLines() {}

    static boolean enabled(CampaignSavedData d) {
        return CampaignCities.enabled(d) && d.config.get("rails") > 0;
    }

    /** The work on one line: its plan being made or built. Server thread only; not saved (rebuilt from CampaignRailData). */
    private static final class Work {
        final int id;
        int phase;                    // 0 to plan, 1 planning, 2 virtual run, 5 building
        CompletableFuture<Object[]> future;
        RailBuild build;
        CityPlan plan;
        CampaignCityWork work;
        List<Long> chunks = new ArrayList<>();
        /** The batch of chunks being run virtually, the chunk of it and the block in that chunk next looked at. */
        int batch, at, in;
        boolean requested, blockedSome;
        long since;
        final java.util.Set<Long> blocked = new java.util.HashSet<>();
        int attempts;
        long retryAt;
        final UUID owner;
        CampaignCityFarWork remote;
        CampaignCityFarWork access(ServerLevel level) {
            if (remote == null) remote = new CampaignCityFarWork(level, 0, 0, 1, owner);
            return remote;
        }
        void release(ServerLevel level) { if (remote != null) remote.release(level); }

        Work(int id) {
            this.id = id;
            owner = UUID.nameUUIDFromBytes(("radaraddon-rail-" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private static final Map<Integer, Work> WORK = new HashMap<>();
    private static final Map<Integer, CampaignRoadJournal> JOURNALS = new HashMap<>();
    /** A town's station being worked out from its saved snapshot (a town built before RAIL-2), one at a time. */
    private static CompletableFuture<CityStation> STATION_JOB;
    private static int STATION_FOR = -1;
    private static long STATION_SITE;
    /** Town places found without a station, with the site they were looked at for. */
    private static final Map<Integer, Long> NO_STATION = new HashMap<>();

    static CampaignRoadJournal journal(ServerLevel l, int id) {
        CampaignRoadJournal j = JOURNALS.computeIfAbsent(id, k -> new CampaignRoadJournal(200 + k));   // own file zone-2nn.bin
        j.load(l);
        return j;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!CampaignProtection.active(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        CampaignRailData rd = CampaignRailData.get(l);
        int budget = (int) Math.max(1, d.config.get("rail_blocks_tick"));
        for (CampaignRailData.Line ln : rd.lines) {                // undo runs whether or not rails are on (and goes on after a restart)
            if (ln.state != CampaignRailData.UNDONE || budget <= 0) continue;
            CampaignRoadJournal j = journal(l, ln.id);
            if (j.size() == 0) continue;
            budget -= j.undo(l, budget);
            if (j.size() == 0) RadarAddonMod.LOGGER.info("Campaign rail line {} removed", ln.id);
        }
        if (!enabled(d) || !d.initialized || !CampaignConstruction.enabled(l)) {
            for (Work w : WORK.values()) w.release(l);
            return;
        }
        CampaignCityData cd = CampaignCityData.get(l);
        if (l.getGameTime() % EVERY == 0) { stations(l, cd, rd); newLines(l, cd, rd); }
        rd.lines.removeIf(ln -> {                                  // a line not begun whose towns moved or went: dropped
            if (ln.state != CampaignRailData.NONE && ln.state != CampaignRailData.PLANNING || current(cd, rd, ln)) return false;
            Work w = WORK.remove(ln.id);
            if (w != null) w.release(l);
            RadarAddonMod.LOGGER.info("Campaign rails: line {} dropped (town {} or {} no longer stands where it was planned)", ln.id, ln.a, ln.b);
            rd.setDirty();
            return true;
        });
        if (!CampaignConstruction.hasBudget(l)) {
            for (Work w : WORK.values()) w.release(l);
            return;
        }
        CampaignRailRepair.tick(l, cd, rd);
        if (budget == 96 && d.config.get("rail_blocks_tick") == 96 && l.getServer().getAverageTickTime() < 16) budget = 768;
        CampaignRailData.Line busy = null;                         // one line planned or run virtually at a time
        for (CampaignRailData.Line ln : rd.lines) {
            Work w = WORK.get(ln.id);
            if (ln.state == CampaignRailData.PLANNING && w != null && w.phase > 0) { busy = ln; break; }
        }
        for (CampaignRailData.Line ln : rd.lines) {
            if (ln.state == CampaignRailData.BUILDING) {
                Work previous = WORK.get(ln.id);
                if (previous != null && previous.retryAt > l.getGameTime()) continue;
                build(l, rd, ln, budget);
                return;
            }
            if (ln.state != CampaignRailData.NONE && ln.state != CampaignRailData.PLANNING) continue;
            if (busy != null && busy != ln) continue;
            Work w = WORK.computeIfAbsent(ln.id, Work::new);
            prepare(l, d, cd, rd, ln, w);
            if (w.phase > 0) return;
        }
    }

    /** Both towns stand (built) where the line was planned, their stations' ends as they were. */
    static boolean current(CampaignCityData cd, CampaignRailData rd, CampaignRailData.Line ln) {
        if (ln.a < 0 || ln.b < 0 || ln.a >= CampaignCityData.SLOTS || ln.b >= CampaignCityData.SLOTS) return false;
        if (cd.state[ln.a] != CampaignCityData.BUILT || cd.state[ln.b] != CampaignCityData.BUILT) return false;
        CampaignRailData.Station sa = rd.station(ln.a, cd.x[ln.a], cd.z[ln.a]), sb = rd.station(ln.b, cd.x[ln.b], cd.z[ln.b]);
        return sa != null && sb != null && rd.ends(sa, sb, ln);
    }

    // ------------------------------------------------------------------ stations and lines

    /**
     * The stations of the towns that stand or are built: from their plans in memory, else (a town built before RAIL-2, its plan no
     * longer held) worked out once from its saved snapshot by the planner it was built with, one town at a time.
     */
    private static void stations(ServerLevel l, CampaignCityData cd, CampaignRailData rd) {
        if (STATION_JOB != null && STATION_JOB.isDone()) {          // collected whatever became of the town meanwhile
            CityStation st = null;
            int k = STATION_FOR;
            try { st = STATION_JOB.get(); } catch (Exception ex) { RadarAddonMod.LOGGER.warn("Campaign rails: town {}'s station could not be worked out: {}", k, ex.toString()); }
            STATION_JOB = null; STATION_FOR = -1;
            if (k >= 0 && cd.state[k] == CampaignCityData.BUILT && CityPlan.cell(cd.x[k], cd.z[k]) == STATION_SITE) record(rd, cd, k, st);
        }
        for (int k = 0; k < CampaignCityData.SLOTS; k++) {
            if (cd.state[k] != CampaignCityData.BUILDING && cd.state[k] != CampaignCityData.BUILT) continue;
            Long none = NO_STATION.get(k);
            if (rd.station(k, cd.x[k], cd.z[k]) != null || none != null && none == CityPlan.cell(cd.x[k], cd.z[k])) continue;
            CityPlan p = CampaignCityBuild.planOf(k);
            if (p != null) { record(rd, cd, k, p.station); continue; }
            if (cd.state[k] != CampaignCityData.BUILT || cd.heights[k] == null || STATION_JOB != null) continue;
            if (!CityPlanner.compatible(cd.planner[k])) {          // built with another planner: its station is not worked out again (CITY-32: v38 is)
                RadarAddonMod.LOGGER.info("Campaign rails: town {} was built with planner v{} (now v{}): no line from it", k, cd.planner[k], CityPlanner.VERSION);
                record(rd, cd, k, null);
                continue;
            }
            CityHeights h = cd.heights[k];
            CityParams params = CampaignCityBuild.params(cd, k);
            int x = cd.x[k], z = cd.z[k], ex = cd.ex[k], ez = cd.ez[k], ey = cd.ey[k];
            long seed = cd.seed[k];
            STATION_FOR = k;
            STATION_SITE = CityPlan.cell(x, z);
            STATION_JOB = CompletableFuture.supplyAsync(() -> CityPlanner.plan(h, params, x, z, ex, ez, ey, seed).station, CampaignCityBuild.pool());
        }
    }

    private static void record(CampaignRailData rd, CampaignCityData cd, int k, CityStation st) {
        if (st == null) { NO_STATION.put(k, CityPlan.cell(cd.x[k], cd.z[k])); return; }
        CampaignRailData.Station s = new CampaignRailData.Station();
        s.siteX = cd.x[k]; s.siteZ = cd.z[k];
        s.x = st.outerX(); s.y = st.trackY(); s.z = st.outerZ(); s.h = RailGeom.heading(st.ux, st.uz);
        rd.stations.put(k, s);
        rd.setDirty();
        RadarAddonMod.LOGGER.info("Campaign rails: town {}'s station ends at {},{} level {} heading {}", k, s.x, s.z, s.y, s.h);
    }

    static void completed(ServerLevel l, CampaignCityData cd, int slot, CityStation station) {
        CampaignRailData rd = CampaignRailData.get(l);
        if (rd.station(slot,cd.x[slot],cd.z[slot]) == null) record(rd,cd,slot,station);
    }

    // Join different connected components. A failed or explicitly undone pair stays excluded.
    private static void newLines(ServerLevel l, CampaignCityData cd, CampaignRailData rd) {
        // The native backbone already spans the continent. Keep manual lines and their undo journals.
        if (CampaignTrunkRoads.active() || rd.lines.size() >= MAX_LINES) return;
        int n = CampaignCityData.SLOTS;
        int[] group = new int[n];
        for (int i=0; i<n; i++) group[i]=i;
        for (var line : rd.lines) {
            if (line.state == CampaignRailData.UNDONE || line.state == CampaignRailData.FAILED || !current(cd,rd,line)) continue;
            int from=group[line.b], to=group[line.a];
            for (int i=0; i<n; i++) if (group[i]==from) group[i]=to;
        }
        int a=-1, b=-1;
        double best=LINE_MAX;
        for (int i=0; i<n; i++) {
            if (cd.state[i]!=CampaignCityData.BUILT) continue;
            var start=rd.station(i,cd.x[i],cd.z[i]);
            if(start==null) continue;
            for(int j=i+1; j<n; j++) {
                if(group[i]==group[j] || cd.state[j]!=CampaignCityData.BUILT) continue;
                var end=rd.station(j,cd.x[j],cd.z[j]);
                if(end==null || rd.linked(start,end)) continue;
                double distance=Math.hypot(start.x-end.x,start.z-end.z);
                if(distance<best) { a=i; b=j; best=distance; }
            }
        }
        if(a<0) return;
        var sa=rd.stations.get(a);
        var sb=rd.stations.get(b);
        CampaignRailData.Line ln = new CampaignRailData.Line();
        ln.id = rd.nextId++;
        ln.a = a; ln.b = b;
        ln.ends = new int[]{sa.x, sa.y, sa.z, sa.h, sb.x, sb.y, sb.z, sb.h};
        rd.lines.add(ln);
        rd.setDirty();
        RadarAddonMod.LOGGER.info("Campaign rails: line {} from town {} to town {} ({} apart)", ln.id, a, b, (int) best);
    }

    private static void prepare(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignRailData rd, CampaignRailData.Line ln, Work w) {
        switch (w.phase) {
            case 0 -> {
                ln.state = CampaignRailData.PLANNING;
                w.future = plan(l, d, cd, rd, ln, w.blocked);
                w.phase = 1;
            }
            case 1 -> {
                if (!w.future.isDone()) return;
                Object[] got;
                try { got = w.future.get(); } catch (Exception ex) { got = new Object[]{null, null, ex.toString()}; }
                w.future = null;
                if (got[0] == null) { fail(l, rd, ln, "没有能走的线（" + got[2] + "）"); return; }
                w.build = (RailBuild) got[0];
                w.plan = ((CampaignCityWork.Index) got[1]).plan;
                w.work = new CampaignCityWork();
                w.work.install((CampaignCityWork.Index) got[1]);
                w.chunks = new ArrayList<>(w.work.order);         // along the line (the plan's own order), a batch at a time
                w.batch = 0; w.at = 0; w.in = 0; w.requested = false; w.blockedSome = false;
                w.phase = 2;
            }
            case 2 -> verify(l, rd, ln, w);
            default -> {}
        }
    }

    /**
     * The line planned on the planner's thread: {RailBuild, its plan of blocks, why not}. The route and its levels on the search's
     * memo of the generator's heights (an 8-block grid: hundreds of thousands of states read it), then the track and earthworks along
     * that route again on the generator's own height of every column ({@link #exactTerrain}: what a restart builds them on again).
     */
    private static CompletableFuture<Object[]> plan(ServerLevel l, CampaignSavedData d, CampaignCityData cd, CampaignRailData rd, CampaignRailData.Line ln, java.util.Set<Long> blocked) {
        CampaignRailRoads roads = new CampaignRailRoads(l);
        RailTerrain coarse = terrain(l, CampaignCities.genTerrain(l), d, cd, ln, blocked, roads);
        RailTerrain fine = terrain(l, railTerrain(l), d, cd, ln, blocked, roads);
        int[] e = ln.ends;
        CityRailLine.Keep keep = keepOut(cd);
        RailParams p = params();
        return CompletableFuture.supplyAsync(() -> {
            StringBuilder why = new StringBuilder();
            RailBuild route = new RailPlanner(coarse, p, null).link(e[0], e[1], e[2], e[3], e[4], e[5], e[6], e[7], why);
            if (route == null) return new Object[]{null, null, why.toString()};
            long t0 = System.nanoTime();
            RailBuild b = new RailPlanner(fine, p, null).buildLevelled(CampaignRailData.levelled(route.nodes));
            b.expanded = route.expanded;
            b.log.addAll(route.log);
            b.log.add(String.format(java.util.Locale.ROOT, "earthworks on every column's own height: %d ms, viaduct %d, tunnel %d, crossings %d", (System.nanoTime() - t0) / 1_000_000, b.viaduct, b.tunnel, b.crossings));
            return indexed(b,keep);
        }, CampaignCityBuild.pool());
    }

    /**
     * The generator's heights column by column, kept for one plan (no grid: the earthworks meet every column's ground). The same
     * every time (world generation's own base heights), so a restart rebuilds the frozen line's blocks as they were planned.
     */
    private static CityTerrain railTerrain(ServerLevel l) {
        // Capture once on the main thread. Use exact columns, never the coarse city-search grid.
        return exactTerrain(l, CampaignCityNoise.capture(l));
    }

    static CityTerrain exactTerrain(ServerLevel l) {
        return exactTerrain(l, null);
    }

    private static CityTerrain exactTerrain(ServerLevel l, CampaignCityNoise noise) {
        java.util.concurrent.ConcurrentHashMap<Long, Integer> floor = new java.util.concurrent.ConcurrentHashMap<>(), top = new java.util.concurrent.ConcurrentHashMap<>();
        return new com.yourname.radaraddon.campaign.city.CityTerrain() {
            private int h(java.util.concurrent.ConcurrentHashMap<Long, Integer> m, int x, int z, net.minecraft.world.level.levelgen.Heightmap.Types type) {
                long k = CityPlan.cell(x, z);
                Integer v = m.get(k);
                if (v == null) { v = noise == null ? CampaignTerrain.genRaw(l, x, z, type) : noise.height(x, z, type); m.putIfAbsent(k, v); }
                return v;
            }
            @Override public int ground(int x, int z) { return h(floor, x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG) - 1; }
            @Override public int water(int x, int z) {
                int f = h(floor, x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG), t = h(top, x, z, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG);
                return t > f ? t - 1 : Integer.MIN_VALUE;
            }
            @Override public int seaLevel() { return l.getSeaLevel(); }
        };
    }

    static RailParams params() {
        RailParams p = new RailParams();
        var guide = com.yourname.radaraddon.worldgen.continent.ContinentTerrain.guide();
        p.legacyBridges = guide != null && !guide.v9();
        p.track = CityStation.TRACK_BLOCK;
        p.flatCrossings = true;   // CITY-28: a level crossing level over the road's paving, else a bridge over it
        p.overbridge = true;
        p.greed = 1.5;
        p.trunkWeight = 1.5;
        return p;
    }

    /** Town discs (and TOWN_KEEP round them) keep the earthworks out; the track itself is laid there. */
    private static CityRailLine.Keep keepOut(CampaignCityData cd) {
        List<int[]> towns = new ArrayList<>();
        for (int k = 0; k < CampaignCityData.SLOTS; k++) if (cd.vertex(k)) towns.add(new int[]{cd.x[k], cd.z[k], cd.radius[k] + TOWN_KEEP});
        return (x, z) -> { for (int[] q : towns) if (Math.hypot(x - q[0], z - q[1]) < q[2]) return true; return false; };
    }

    /**
     * The line's terrain: the generator's heights {@code g}, blocked in the towns but their
     * stations' corridors out from the two ends, near campaign nodes and where the virtual run met someone's block; the roads'
     * paving (a level crossing on it, else a bridge over it; a road's own bridge blocked).
     */
    private static RailTerrain terrain(ServerLevel l, CityTerrain g, CampaignSavedData d, CampaignCityData cd, CampaignRailData.Line ln, java.util.Set<Long> blocked, CampaignRailRoads roads) {
        List<int[]> towns = new ArrayList<>();
        for (int k = 0; k < CampaignCityData.SLOTS; k++) if (cd.vertex(k)) towns.add(new int[]{cd.x[k], cd.z[k], cd.radius[k] + TOWN_MARGIN});
        List<double[]> nodes = new ArrayList<>();
        for (CampaignNode n : d.nodes.values()) if (!n.disabled && Double.isFinite(n.pos.lengthSqr())) nodes.add(new double[]{n.pos.x, n.pos.z});
        java.util.Set<Long> keep = new java.util.HashSet<>(blocked);
        int[] e = ln.ends;
        return new RailTerrain() {
            @Override public int ground(int x, int z) { return g.ground(x, z); }
            @Override public int water(int x, int z) { return g.water(x, z); }
            @Override public boolean blocked(int x, int z) {
                if (keep.contains(CityPlan.cell(x, z)) || roads.elevated(x,z)) return true;
                if (corridor(x, z, e[0], e[2], e[3]) || corridor(x, z, e[4], e[6], e[7])) return false;
                for (int[] q : towns) if (Math.hypot(x - q[0], z - q[1]) < q[2]) return true;
                for (double[] q : nodes) if (Math.hypot(x - q[0], z - q[1]) < 64) return true;
                return false;
            }
            @Override public int road(int x, int z) { return roads.height(x,z); }
        };
    }

    /** (x, z) lies on a station's way out: within CORRIDOR across its axis, from its outer end out to CORRIDOR_OUT. */
    private static boolean corridor(int x, int z, int ox, int oz, int h) {
        int dx = RailGeom.DX[h], dz = RailGeom.DZ[h];
        int along = (x - ox) * dx + (z - oz) * dz, across = Math.abs((x - ox) * -dz + (z - oz) * dx);
        return along >= -1 && along <= CORRIDOR_OUT && across <= CORRIDOR;
    }

    private static Object[] indexed(RailBuild b, CityRailLine.Keep keep) {
        var plan = CityRailLine.plan(b, CityStation.TRACK_BLOCK, keep);
        return new Object[]{b, new CampaignCityWork.Index(plan), ""};
    }

    /**
     * The virtual run: a batch of the plan's chunks borrowed at a time, every block of the plan there looked at; a column holding
     * someone's block (a player's build, a village, protection) is kept out and the line planned again (up to MAX_ATTEMPTS). Then frozen.
     */
    private static void verify(ServerLevel l, CampaignRailData rd, CampaignRailData.Line ln, Work w) {
        if (w.batch * BATCH < w.chunks.size()) {
            List<Long> batch = w.chunks.subList(w.batch * BATCH, Math.min(w.chunks.size(), (w.batch + 1) * BATCH));
            long key = batch.get(0);
            if (!w.access(l).claim(l, key)) {
                if (!w.requested) { w.requested = true; w.since = l.getGameTime(); }
                if (l.getGameTime() - w.since > 6000) {
                    w.release(l);
                    reset(rd, ln, w, "沿线区块暂不可用，稍后重试");
                }
                return;
            }
            CampaignCityWork cw = w.work;
            CampaignRoadGround ground = new CampaignRoadGround(l);
            net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
            long t0 = System.nanoTime();
            int looked = 0;
            for (; w.at < batch.size(); w.at++, w.in = 0) {
                int[] list = cw.byChunk.get(batch.get(w.at));
                for (; list != null && w.in < list.length - 1; w.in++) {
                    if (looked++ >= VERIFY_PER_TICK || (looked & 63) == 0 && System.nanoTime() - t0 > TICK_NANOS) return;   // on next tick
                    int i = list[1 + w.in], x = cw.ox[i], y = cw.oy[i], z = cw.oz[i];
                    if(CampaignTrunkRoads.net().reserved(x,z,1)){
                        w.blockedSome|=w.blocked.add(CityPlan.cell(x,z));continue;
                    }
                    boolean keep = ground.classify(x,y,z) == RoadGroundProbe.KEEP;
                    String name = cw.plan.palette.get(cw.oid[i]);
                    if (!keep && !name.startsWith(CityStation.TRACK_BLOCK+"[")) continue;
                    pos.set(x, y, z);
                    var cur = l.getBlockState(pos);
                    var target = CampaignCityBuild.state(name);
                    if (cur == target) continue;   // already as planned (the town's own track at its station's end)
                    if (CampaignRailBlocks.track(cur) && CampaignRailBlocks.track(target)) {
                        int axis=CampaignRailBlocks.axes(target);
                        if (!keep && cur.getBlock()==target.getBlock() && axis!=0 && (CampaignRailBlocks.axes(CampaignRailBlocks.merge(cur,target)) & axis)==axis) continue;
                        // Three axes in one block or an incompatible material cannot make a Create crossing.
                        w.blockedSome |= w.blocked.add(CityPlan.cell(x,z));
                        continue;
                    }
                    if (keep && !CampaignRoads.placedByRoads(l, pos, cur)) w.blockedSome |= w.blocked.add(CityPlan.cell(x, z));
                }
            }
            w.release(l);
            w.batch++; w.at = 0; w.in = 0; w.requested = false;
            return;
        }
        if (w.blockedSome) {
            if (++w.attempts >= MAX_ATTEMPTS) { fail(l, rd, ln, "沿线总碰到别人的方块（" + w.blocked.size() + " 列）"); return; }
            RadarAddonMod.LOGGER.info("Campaign rails: line {} met {} kept columns; planned again round them ({}/{})", ln.id, w.blocked.size(), w.attempts, MAX_ATTEMPTS);
            w.phase = 0;
            w.plan = null; w.build = null; w.work = null;
            return;
        }
        ln.freeze(w.build.nodes);                                 // frozen: the route saved, the line built (and after a restart rebuilt) from it
        long[] bl = new long[w.blocked.size()];
        int q = 0;
        for (long c : w.blocked) bl[q++] = c;
        ln.blocked = bl;
        ln.state = CampaignRailData.BUILDING;
        ln.done.clear();
        rd.setDirty();
        w.phase = 5;                                              // built from the virtual run's own unpacked plan (its cursors untouched)
        RadarAddonMod.LOGGER.info("Campaign rails: line {} planned for good: {} ({} blocks)", ln.id, String.join("; ", w.build.log), w.plan.size());
        tellNear(l, ln, String.format(java.util.Locale.ROOT, "铁路 %d：两座城之间 %.0f 格，高架 %d 格、隧道 %d 格、坡 %d 段，开始施工（人在附近的区块先建）", ln.id, w.build.length, w.build.viaduct, w.build.tunnel, w.build.ramps));
    }

    private static void fail(ServerLevel l, CampaignRailData rd, CampaignRailData.Line ln, String why) {
        Work w = WORK.get(ln.id);
        if (w != null) w.release(l);
        ln.state = CampaignRailData.FAILED;
        ln.why = why;
        rd.setDirty();
        WORK.remove(ln.id);
        RadarAddonMod.LOGGER.info("Campaign rails: line {} given up: {}", ln.id, why);
    }

    private static void reset(CampaignRailData rd, CampaignRailData.Line ln, Work w, String why) {
        w.phase = 0; w.plan = null; w.build = null; w.work = null; w.requested = false; w.batch = 0; w.at = 0; w.in = 0;
        ln.state = CampaignRailData.NONE;
        ln.why = why;
        rd.setDirty();
    }

    // ------------------------------------------------------------------ building

    private static int build(ServerLevel l, CampaignRailData rd, CampaignRailData.Line ln, int budget) {
        if (budget <= 0 || l.players().isEmpty()) return 0;
        Work w = WORK.computeIfAbsent(ln.id, Work::new);
        if (w.phase != 5) {                                       // after a restart: the plan rebuilt from the frozen route
            if (w.future == null) {
                CampaignSavedData d = CampaignSavedData.get(l);
                CampaignCityData cd = CampaignCityData.get(l);
                java.util.Set<Long> blocked = new java.util.HashSet<>();
                for (long c : ln.blocked) blocked.add(c);
                RailTerrain t = terrain(l, railTerrain(l), d, cd, ln, blocked, new CampaignRailRoads(l));
                List<int[]> nodes = ln.route();
                CityRailLine.Keep keep = keepOut(cd);
                RailParams p = params();
                w.future = CompletableFuture.supplyAsync(() -> {
                    RailBuild b = new RailPlanner(t, p, null).buildLevelled(nodes);
                    return indexed(b,keep);
                }, CampaignCityBuild.pool());
                return 0;
            }
            if (!w.future.isDone()) return 0;
            try {
                Object[] got = w.future.get();
                w.build = (RailBuild) got[0];
                var index = (CampaignCityWork.Index) got[1];
                w.plan = index.plan;
                w.work = new CampaignCityWork();
                w.work.install(index);
            } catch (Exception ex) {
                RadarAddonMod.LOGGER.warn("Campaign rails: line {} could not be rebuilt: {}", ln.id, ex.toString());
                w.future = null;
                return 0;
            }
            w.future = null;
            w.phase = 5;
        }
        CampaignCityWork cw = w.work;
        long now = l.getGameTime();
        if (cw.orderedAt == Long.MIN_VALUE || now - cw.orderedAt >= 100) {
            cw.order.removeIf(ln.done::contains);
            cw.order.sort(java.util.Comparator.comparingDouble(c -> nearest(l, ChunkPos.getX(c) * 16 + 8, ChunkPos.getZ(c) * 16 + 8)));
            cw.orderedAt = now;
        }
        CampaignRoadJournal j = journal(l, ln.id);
        CampaignRoadGround ground = new CampaignRoadGround(l);
        boolean[] done = {false};
        int written = 0;
        long t0 = System.nanoTime();
        for (long c : cw.order) {
            if (written >= budget || System.nanoTime() - t0 > TICK_NANOS) break;
            if (ln.done.contains(c)) continue;
            if (!w.access(l).claim(l,c)) break;
            written += cw.write(l, j, ground, c, budget - written, cw::state, done, ln.done);
            if (done[0]) {
                ln.done.add(c);
                rd.setDirty();
                cw.reshape(l, c, ln.done);
                CampaignFarPreparation.changed(l,ChunkPos.getX(c),ChunkPos.getZ(c));
                w.release(l);
            }
            break;
        }
        int left = cw.plan.railCurves.size() - cw.curvesDone.size();
        if (left > 0 && ln.done.size() >= cw.byChunk.size())
            left = w.access(l).curves(l,cw,ln.done,true);
        if (cw.pendingCurve >= 0) {
            double[] curve = cw.plan.railCurves.get(cw.pendingCurve);
            cw.pendingCurve = -1;
            w.release(l);
            w.retryAt = now + 200;
            String reason = "待接轨 " + net.minecraft.core.BlockPos.containing(curve[0],curve[1],curve[2])
                    + " → " + net.minecraft.core.BlockPos.containing(curve[3],curve[4],curve[5]);
            if (!reason.equals(ln.why)) {
                ln.why = reason;
                rd.setDirty();
                RadarAddonMod.LOGGER.warn("Campaign rails: line {} {}", ln.id, reason);
            }
        }
        if (ln.done.size() >= cw.byChunk.size() && left == 0) {
            w.release(l);
            ln.why = "";
            ln.state = CampaignRailData.BUILT;
            rd.setDirty();
            WORK.remove(ln.id);
            RadarAddonMod.LOGGER.info("Campaign rail line {} complete ({} blocks journaled)", ln.id, j.size());
            tellNear(l, ln, "铁路 " + ln.id + " 建成了：两座城的车站接通，可以放 Create 的火车");
        }
        return written;
    }

    // ------------------------------------------------------------------ helpers, commands

    private static double nearest(ServerLevel l, int x, int z) {
        double best = Double.MAX_VALUE;
        for (ServerPlayer pl : l.players()) { var q = CampaignIntel.playerPos(pl); best = Math.min(best, Math.hypot(q.x - x, q.z - z)); }
        return best;
    }

    private static boolean near(ServerLevel l, int x, int z, double r) {
        return nearest(l, x, z) <= r;
    }

    /** A player within 600 of the straight between the line's two ends. */
    private static boolean nearLine(ServerLevel l, CampaignRailData.Line ln) {
        int ax = ln.ends[0], az = ln.ends[2], bx = ln.ends[4], bz = ln.ends[6];
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        for (ServerPlayer pl : l.players()) {
            var q = CampaignIntel.playerPos(pl);
            double t = l2 <= 0 ? 0 : Math.max(0, Math.min(1, ((q.x - ax) * dx + (q.z - az) * dz) / l2));
            if (Math.hypot(q.x - (ax + t * dx), q.z - (az + t * dz)) <= 600) return true;
        }
        return false;
    }

    private static void tellNear(ServerLevel l, CampaignRailData.Line ln, String msg) {
        RadarAddonMod.LOGGER.info("Campaign rails: {}", msg);
        net.minecraft.network.chat.Component line = net.minecraft.network.chat.Component.literal("[铁路] " + msg);
        int ax = ln.ends[0], az = ln.ends[2], bx = ln.ends[4], bz = ln.ends[6];
        for (ServerPlayer pl : l.players()) {
            var q = CampaignIntel.playerPos(pl);
            if (Math.min(Math.hypot(q.x - ax, q.z - az), Math.hypot(q.x - bx, q.z - bz)) <= CampaignCities.TELL_NEAR || nearLine(l, ln)) pl.sendSystemMessage(line);
        }
    }

    static String status(ServerLevel l) {
        CampaignRailData rd = CampaignRailData.get(l);
        StringBuilder sb = new StringBuilder();
        sb.append("车站 ").append(rd.stations.size()).append(" 座，线路 ").append(rd.lines.size()).append(" 条\n");
        if (!enabled(CampaignSavedData.get(l))) sb.append("城际铁路未开启（/campaign config rails 1，城镇也要开）\n");
        for (CampaignRailData.Line ln : rd.lines) {
            sb.append("铁路").append(ln.id).append("：城").append(ln.a).append(" — 城").append(ln.b).append(' ').append(CampaignRailData.STATES[Math.min(ln.state, CampaignRailData.STATES.length - 1)]);
            Work w = WORK.get(ln.id);
            if (w != null && ln.state == CampaignRailData.PLANNING) sb.append(w.phase == 1 ? " 定线中" : w.phase == 2 ? " 虚拟施工 第" + (w.batch + 1) + "批" : "");
            if (w != null && w.work != null && ln.state == CampaignRailData.BUILDING) sb.append(" 区块 ").append(ln.done.size()).append('/').append(w.work.byChunk.size());
            if (ln.state == CampaignRailData.NONE) sb.append(" 等待后台施工");
            if (!ln.why.isEmpty() && ln.state != CampaignRailData.BUILT) sb.append("（").append(ln.why).append("）");
            if (ln.state == CampaignRailData.UNDONE && journal(l, ln.id).size() > 0) sb.append(" 拆除中 还剩 ").append(journal(l, ln.id).size()).append(" 格");
            sb.append('\n');
        }
        if (rd.lines.isEmpty()) sb.append("还没有铁路（两座有车站的城都建成后自动连，最大站距 24000 格）\n");
        return sb.toString();
    }

    static String undo(ServerLevel l, int id) {
        CampaignRailData rd = CampaignRailData.get(l);
        CampaignRailData.Line ln = rd.line(id);
        if (ln == null || ln.state == CampaignRailData.UNDONE) return "没有铁路 " + id;
        Work w = WORK.remove(id);
        if (w != null) w.release(l);
        ln.state = CampaignRailData.UNDONE;
        ln.why = "已拆除，这两座城不再自动连";
        rd.setDirty();
        return "铁路 " + id + " 拆除中：恢复 " + journal(l, id).size() + " 格（玩家后来改过的不动）";
    }

    /** /campaign rails status | undo <id> (OP). */
    static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> node() {
        return net.minecraft.commands.Commands.literal("rails").requires(s -> s.hasPermission(2))
            .then(net.minecraft.commands.Commands.literal("status").executes(c -> { for (String line : status(c.getSource().getServer().overworld()).split("\n")) c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false); return 1; }))
            .then(net.minecraft.commands.Commands.literal("undo").then(net.minecraft.commands.Commands.argument("id", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                .executes(c -> { String r = undo(c.getSource().getServer().overworld(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "id")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })));
    }

    @SubscribeEvent
    public static void save(net.minecraftforge.event.level.LevelEvent.Save e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) for (CampaignRoadJournal j : JOURNALS.values()) j.save(l.getServer());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        CampaignRailRepair.clear();
        WORK.clear(); JOURNALS.clear(); NO_STATION.clear();
        if (STATION_JOB != null) STATION_JOB.cancel(true);
        STATION_JOB = null; STATION_FOR = -1;
    }
}
