package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlanner;
import com.yourname.radaraddon.campaign.road.RoadArea;
import com.yourname.radaraddon.campaign.road.RoadEdge;
import com.yourname.radaraddon.campaign.road.RoadGraph;
import com.yourname.radaraddon.campaign.road.RoadKind;
import com.yourname.radaraddon.campaign.road.RoadLine;
import com.yourname.radaraddon.campaign.road.RoadMetrics;
import com.yourname.radaraddon.campaign.road.RoadParams;
import com.yourname.radaraddon.campaign.road.RoadPlanGuard;
import com.yourname.radaraddon.campaign.road.RoadPlanner;
import com.yourname.radaraddon.campaign.road.RoadSection;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import com.yourname.radaraddon.campaign.road.RoadColumnGate;
import com.yourname.radaraddon.campaign.road.RoadVertex;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * RD-5 test bench (user 11-02: "a command that makes a ~1000 m road near me between two random points, and a town at the same
 * time"): {@code /campaign roads test [length]} picks a start 40–120 blocks from the player and an end {@code length} away in a
 * random dry direction, plans that one road with the real planner (worker thread on generator noise), builds it at once with the
 * real builder (no virtual run, chunks along it borrowed a few sections ahead), and puts a town with the real city planner at the
 * far end, the road ending at its edge exactly as a campaign city's does. Works without a running campaign; nothing of it is a
 * campaign vertex. Own journals (zone-90 road, zone-91 town) so {@code /campaign roads test undo} puts the ground back.
 * State is per server run (a restart forgets the plan; the journals and their undo stay). Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class CampaignRoadTest {
    static final int ZONE = -1, ROAD_JOURNAL = 90, CITY_JOURNAL = 91, A_ID = 8100, B_ID = 8101;
    static final int BUDGET = 400, LEASE_AHEAD = 6;
    static final UUID OWNER = UUID.nameUUIDFromBytes("radaraddon-road-test".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final String[] PHASES = {"规划道路", "修路 + 城镇准备", "完成", "失败", "拆除中"};
    static final int PLAN = 0, BUILD = 1, DONE = 2, FAILED = 3, UNDO = 4;

    private static State st;
    private static CampaignRoadJournal roadJournal, cityJournal;

    private CampaignRoadTest() {}

    private static final class State {
        int phase = PLAN, ax, az, bx, bz, cx, cz, radius;
        UUID player;
        long startedAt, lastLease;
        CampaignRoadJob job;
        RoadParams params;
        RoadGraph graph;
        CampaignRoadBuilder builder;
        String why = "";
        boolean roadDone, cityDone, announcedRoad;
        // town
        int cityPhase;            // 0 wait entry, 1 lease, 2 snapshot, 3 plan, 4 build, 5 done, 6 empty
        CityHeights heights;
        int snap, x0, z0, size;
        int[] entry;
        CompletableFuture<CityPlan> future;
        CampaignCityWork work;
        final java.util.Set<Long> doneChunks = new java.util.HashSet<>();
    }

    static CampaignRoadJournal roadJournal(ServerLevel l) {
        if (roadJournal == null) roadJournal = new CampaignRoadJournal(ROAD_JOURNAL);
        roadJournal.load(l);
        return roadJournal;
    }

    static CampaignRoadJournal cityJournal(ServerLevel l) {
        if (cityJournal == null) cityJournal = new CampaignRoadJournal(CITY_JOURNAL);
        cityJournal.load(l);
        return cityJournal;
    }

    /** For CampaignRoads.placedByRoads: the test road's own blocks are road, not someone's building. */
    static CampaignRoadJournal journalIfLoaded() {
        return roadJournal;
    }

    // ------------------------------------------------------------------ commands

    static String start(ServerLevel l, ServerPlayer p, int length) {
        if (st != null && (st.phase == PLAN || st.phase == BUILD || st.phase == UNDO)) return "已有测试在进行：" + status(l);
        if (roadJournal(l).size() > 0 || cityJournal(l).size() > 0) return "上一次的测试路/城镇还在（" + (roadJournal.size() + cityJournal.size()) + " 格），先 /campaign roads test undo";
        int radius = CampaignCities.PARAMS.radius;
        Random r = new Random();
        double px = p.getX(), pz = p.getZ();
        int[] pick = null;
        for (int attempt = 0; attempt < 48 && pick == null; attempt++) {
            double a0 = r.nextDouble() * Math.PI * 2, off = 40 + r.nextDouble() * 80;
            double ax = px + Math.cos(a0) * off, az = pz + Math.sin(a0) * off;
            double dir = r.nextDouble() * Math.PI * 2;
            double bx = ax + Math.cos(dir) * length, bz = az + Math.sin(dir) * length;
            // the town centre stands radius + 30 beyond the road's end point, on the same line
            double cx = bx + Math.cos(dir) * (radius + 30), cz = bz + Math.sin(dir) * (radius + 30);
            if (!dry(l, ax, az) || !dry(l, bx, bz) || !dry(l, cx, cz) || !dry(l, (ax + bx) / 2, (az + bz) / 2)) continue;
            pick = new int[]{(int) Math.floor(ax), (int) Math.floor(az), (int) Math.floor(cx), (int) Math.floor(cz)};
        }
        if (pick == null) return "附近 48 次随机都碰到水，换个陆地多的地方再试";
        // CITY-8: the town's radius for its ground (larger on water and hills), as campaign sites get it
        radius = com.yourname.radaraddon.campaign.city.CitySiting.radius(CampaignCities.terrain(l), pick[2], pick[3], radius);
        State s = new State();
        s.player = p.getUUID();
        s.ax = pick[0]; s.az = pick[1]; s.cx = pick[2]; s.cz = pick[3]; s.bx = s.cx; s.bz = s.cz; s.radius = radius;
        s.startedAt = l.getGameTime();
        s.params = CampaignRoads.PARAMS.copy();
        List<RoadVertex> vs = new ArrayList<>();
        vs.add(new RoadVertex(A_ID, s.ax, s.az, RoadVertex.NODE));
        vs.add(new RoadVertex(B_ID, s.cx, s.cz, RoadVertex.CITY));      // the town is the vertex, as in the campaign
        RoadArea area = RoadArea.open();
        area.nodeObstacles.add(new double[]{s.cx, s.cz, radius + 4});    // the road stops at the town's edge (CITY-2)
        CampaignRoadJob[] made = new CampaignRoadJob[1];
        Thread worker = new Thread(() -> made[0].run(), "radaraddon-road-test");
        worker.setDaemon(true);
        CampaignRoadNoise noise = CampaignRoadNoise.capture(l, area, worker);
        RoadColumnGate gate = noise == null ? new RoadColumnGate(area, worker) : null;
        RoadTerrain terrain = noise != null ? noise : gate;
        RoadPlanner planner = new RoadPlanner(vs, null, terrain, s.params);
        made[0] = new CampaignRoadJob(ZONE, planner, worker, gate,
                gate == null ? null : new CampaignRoadLevelTerrain(l, area), s.startedAt, new RoadPlanGuard(vs, area.nodeObstacles.toArray(new double[0][])));
        s.job = made[0];
        st = s;
        worker.start();
        RadarAddonMod.LOGGER.info("Campaign road test: {} m road {},{} -> town {},{} (radius {}), {}", length, s.ax, s.az, s.cx, s.cz, radius, noise != null ? "worker thread" : "worker with budgeted server columns");
        return "测试开始：起点 (" + s.ax + ", " + s.az + ") 在你" + CampaignRoadCommands.direction(s.ax - px, s.az - pz) + " " + Math.round(Math.hypot(s.ax - px, s.az - pz))
                + " 格；城镇中心 (" + s.cx + ", " + s.cz + ") 在你" + CampaignRoadCommands.direction(s.cx - px, s.cz - pz) + " " + Math.round(Math.hypot(s.cx - px, s.cz - pz))
                + " 格（半径 " + radius + "）。规划约需 " + Math.max(5, length / 50) + " s，之后直接开修，沿路区块自动借用；进度 /campaign roads test status";
    }

    private static boolean dry(ServerLevel l, double x, double z) {
        int floor = CampaignTerrain.genHeight(l, (int) x, (int) z, Heightmap.Types.OCEAN_FLOOR_WG), top = CampaignTerrain.genHeight(l, (int) x, (int) z, Heightmap.Types.WORLD_SURFACE_WG);
        return top <= floor && floor > l.getSeaLevel();
    }

    static String status(ServerLevel l) {
        if (st == null) return "没有测试在进行" + (roadJournal(l).size() + cityJournal(l).size() > 0 ? "（上次的测试还有 " + (roadJournal.size() + cityJournal.size()) + " 格可 undo）" : "");
        State s = st;
        StringBuilder sb = new StringBuilder("测试 ").append(PHASES[s.phase]).append(" 已用 ").append((l.getGameTime() - s.startedAt) / 20).append(" s");
        if (s.phase == PLAN && s.job != null) sb.append(" | ").append(s.job.progress());
        if (s.graph != null) sb.append(" | 路 ").append(s.roadDone ? "已修完" : s.builder == null ? "" : s.builder.status()).append(" 日志 ").append(roadJournal(l).size()).append(" 格");
        String[] cp = {"等路的终点", "借区块", "读地面", "规划", "施工", "已建成", "规划为空"};
        if (s.graph != null) sb.append(" | 城镇 ").append(cp[Math.min(s.cityPhase, cp.length - 1)]);
        if (s.work != null && s.work.plan != null) sb.append(" 房 ").append(s.work.plan.houses.size()).append(" 块 ").append(s.work.plan.size()).append(" 区块 ").append(s.doneChunks.size()).append('/').append(s.work.byChunk.size());
        if (!s.why.isEmpty()) sb.append(" | ").append(s.why);
        return sb.toString();
    }

    static String undo(ServerLevel l) {
        if (st != null && st.job != null && !st.job.done()) st.job.cancel();
        AmmoChunkLeases.release(l, OWNER);
        State s = new State();
        s.phase = UNDO;
        s.startedAt = l.getGameTime();
        st = s;
        return "测试路和城镇拆除中：" + (roadJournal(l).size() + cityJournal(l).size()) + " 格（只复原测试自己放的、之后没被改过的方块；未加载区块等加载后继续）";
    }

    // ------------------------------------------------------------------ tick

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD || st == null) return;
        State s = st;
        try {
            switch (s.phase) {
                case PLAN -> plan(l, s);
                case BUILD -> build(l, s);
                case UNDO -> {
                    int left = BUDGET;
                    left -= roadJournal(l).undo(l, left);
                    if (left > 0) cityJournal(l).undo(l, left);
                    if (roadJournal.size() == 0 && cityJournal.size() == 0) { st = null; tell(l, s, "测试路和城镇已拆除"); roadJournal.save(l.getServer()); cityJournal.save(l.getServer()); }
                }
                default -> {}
            }
        } catch (RuntimeException ex) {
            RadarAddonMod.LOGGER.error("Campaign road test failed", ex);
            s.phase = FAILED;
            s.why = ex.toString();
            AmmoChunkLeases.release(l, OWNER);
            tell(l, s, "测试出错：" + ex + "（日志有堆栈）");
        }
    }

    private static void plan(ServerLevel l, State s) {
        if (s.job.needsServer()) s.job.serve();
        if (!s.job.done()) return;
        if (s.job.failed()) { s.phase = FAILED; s.why = "规划失败：" + s.job.error(); tell(l, s, s.why); return; }
        s.graph = s.job.result();
        RoadMetrics m = RoadMetrics.of(s.graph, s.params);
        s.builder = new CampaignRoadBuilder(ZONE, s.params);
        s.builder.reset(s.graph);
        s.phase = BUILD;
        RadarAddonMod.LOGGER.info("Campaign road test planned: {} ({} s, {} probes)", m.line(), s.job.elapsedMs() / 1000, s.job.probes());
        tell(l, s, "测试路规划完：" + (int) m.roadLength + " 格，桥 " + m.bridges + " 座，渡口 " + m.ferries + "，不可达 " + m.unroutable + "，用时 " + s.job.elapsedMs() / 1000 + " s。开始修路");
        if (s.graph.usableEdges() == 0) { s.phase = FAILED; s.why = "没有可修的路（" + s.job.planner.log().replace('\n', ' ') + "）"; tell(l, s, s.why); }
    }

    private static void build(ServerLevel l, State s) {
        long now = l.getGameTime();
        if (!s.roadDone) {
            if (now - s.lastLease >= 20) { leaseAhead(l, s); s.lastLease = now; }
            boolean[] dirty = {false};
            s.builder.tick(l, s.graph, roadJournal(l), new CampaignRoadGround(l), BUDGET, dirty, e -> true);
            if (s.builder.idle()) {
                s.roadDone = true;
                roadJournal(l).save(l.getServer());
                tell(l, s, "测试路修完：" + roadJournal.size() + " 格（" + s.builder.status() + "）");
            }
        }
        city(l, s);
        if (s.roadDone && (s.cityPhase >= 5)) {
            s.phase = DONE;
            AmmoChunkLeases.release(l, OWNER);
            cityJournal(l).save(l.getServer());
        }
    }

    /** Borrows the chunks of the next few unbuilt sections (the builder only writes in loaded chunks). */
    private static void leaseAhead(ServerLevel l, State s) {
        int asked = 0;
        for (RoadEdge e : s.graph.edges) {
            if (!e.usable()) continue;
            RoadLine line = s.builder.line(e);
            int sections = line.sections(RoadSection.SECTION), r = s.params.halfWidth + 16;
            for (int sec = 0; sec < sections && asked < LEASE_AHEAD; sec++) {
                if (CampaignRoadBuilder.isDone(e, sec)) continue;
                asked++;
                int from = sec * RoadSection.SECTION, to = Math.min(line.n, from + RoadSection.SECTION);
                int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
                for (int i = from; i < to; i++) { minX = Math.min(minX, line.x[i] - r); maxX = Math.max(maxX, line.x[i] + r); minZ = Math.min(minZ, line.z[i] - r); maxZ = Math.max(maxZ, line.z[i] + r); }
                for (int cx = minX >> 4; cx <= maxX >> 4; cx++) for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) AmmoChunkLeases.request(l, OWNER, new ChunkPos(cx, cz), LeasePurpose.PREPARATION, 1);
            }
        }
    }

    // ------------------------------------------------------------------ town (CampaignCityBuild without the campaign state)

    private static void city(ServerLevel l, State s) {
        switch (s.cityPhase) {
            case 0 -> {
                s.entry = roadEnd(s);
                if (s.entry == null) { s.cityPhase = 6; s.why = "路没有通到城镇边上，城镇不建"; tell(l, s, s.why); return; }
                s.size = CityHeights.span(s.radius);
                s.x0 = s.cx - s.size / 2;
                s.z0 = s.cz - s.size / 2;
                s.heights = new CityHeights(s.x0, s.z0, s.size, l.getSeaLevel());
                s.cityPhase = 1;
            }
            case 1 -> {
                boolean ready = true;
                for (int cx = s.x0 >> 4; cx <= (s.x0 + s.size - 1) >> 4; cx++)
                    for (int cz = s.z0 >> 4; cz <= (s.z0 + s.size - 1) >> 4; cz++) {
                        if (l.getGameTime() % 20 == 0) AmmoChunkLeases.request(l, OWNER, new ChunkPos(cx, cz), LeasePurpose.PREPARATION, 1);
                        if (l.getChunkSource().getChunkNow(cx, cz) == null) ready = false;
                    }
                if (ready) s.cityPhase = 2;
            }
            case 2 -> {
                CampaignRoadGround ground = new CampaignRoadGround(l);
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                long t0 = System.nanoTime();
                int done = 0;
                while (s.snap < s.size * s.size && ((done & 63) != 0 || System.nanoTime() - t0 < CampaignCityBuild.TICK_NANOS)) {
                    int x = s.x0 + s.snap / s.size, z = s.z0 + s.snap % s.size;
                    s.snap++; done++;
                    int floor = ground.floor(x, z), water = Integer.MIN_VALUE;
                    if (!l.getFluidState(p.set(x, floor, z)).isEmpty()) { int y = floor; while (y < l.getMaxBuildHeight() - 1 && !l.getFluidState(p.set(x, y + 1, z)).isEmpty()) y++; water = y; }
                    s.heights.set(x, z, floor - 1, water);
                }
                if (s.snap >= s.size * s.size) {
                    CityHeights h = s.heights;
                    int cx = s.cx, cz = s.cz, ex = s.entry[0], ez = s.entry[1], ey = s.entry[2];
                    long seed = l.getSeed() ^ ((long) cx * 31 + cz);
                    com.yourname.radaraddon.campaign.city.CityParams cp = CampaignCities.PARAMS.copy();
                    cp.radius = s.radius;                       // CITY-8: the site's own radius
                    s.future = CompletableFuture.supplyAsync(() -> CityPlanner.plan(h, cp, cx, cz, ex, ez, ey, seed));
                    s.cityPhase = 3;
                }
            }
            case 3 -> {
                if (!s.future.isDone()) return;
                CityPlan plan;
                try { plan = s.future.get(); } catch (Exception ex) { s.cityPhase = 6; s.why = "城镇规划出错：" + ex; RadarAddonMod.LOGGER.warn("Campaign road test: town planning failed", ex); tell(l, s, s.why); return; }
                s.work = new CampaignCityWork();
                s.work.unpack(plan);
                RadarAddonMod.LOGGER.info("Campaign road test: town at {},{}: {}", s.cx, s.cz, String.join("; ", plan.log));
                if (s.work.ox.length == 0) { s.cityPhase = 6; s.why = "城镇规划为空：" + String.join("；", plan.log); tell(l, s, s.why); return; }
                tell(l, s, "城镇规划完：" + plan.houses.size() + " 栋房、" + plan.size() + " 块，开始建");
                s.cityPhase = 4;
            }
            case 4 -> {
                if (l.getGameTime() % 20 == 0)
                    for (long c : s.work.byChunk.keySet()) if (!s.doneChunks.contains(c)) AmmoChunkLeases.request(l, OWNER, new ChunkPos(ChunkPos.getX(c), ChunkPos.getZ(c)), LeasePurpose.PREPARATION, 1);
                CampaignRoadGround ground = new CampaignRoadGround(l);
                boolean[] done = {false};
                int written = 0;
                for (long c : s.work.order) {
                    if (written >= BUDGET) break;
                    if (s.doneChunks.contains(c) || l.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c)) == null) continue;
                    written += s.work.write(l, cityJournal(l), ground, c, BUDGET - written, id -> CampaignCityBuild.state(s.work.plan.palette.get(id)), done, s.doneChunks);
                    if (done[0]) { s.doneChunks.add(c); s.work.reshape(l, c, s.doneChunks); }
                }
                if (s.doneChunks.size() >= s.work.byChunk.size()) { s.cityPhase = 5; tell(l, s, "城镇建成：" + cityJournal(l).size() + " 格"); }
            }
            default -> {}
        }
    }

    /** As CampaignCityBuild.roadEnd: the built waypoint of the town's edge nearest the centre, outside the apron. {x, z, paved y}. */
    private static int[] roadEnd(State s) {
        int[] best = null;
        double bd = Double.MAX_VALUE;
        for (RoadEdge e : s.graph.edges) {
            if (!e.usable() || (e.a != B_ID && e.b != B_ID)) continue;
            for (int i = 0; i < e.px.length; i++) {
                if (!RoadKind.built(e.kind[i]) || e.kind[i] == RoadKind.APRON) continue;
                double d = Math.hypot(e.px[i] - s.cx, e.pz[i] - s.cz);
                if (d < bd) { bd = d; best = new int[]{e.px[i], e.pz[i], e.py[i] - 1}; }
            }
        }
        return best;
    }

    private static void tell(ServerLevel l, State s, String text) {
        RadarAddonMod.LOGGER.info("Campaign road test: {}", text);
        if (s.player == null) return;
        ServerPlayer p = l.getServer().getPlayerList().getPlayer(s.player);
        if (p != null) p.sendSystemMessage(Component.literal("[路网测试] " + text));
    }

    @SubscribeEvent
    public static void save(LevelEvent.Save e) {
        if (!(e.getLevel() instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (roadJournal != null) roadJournal.save(l.getServer());
        if (cityJournal != null) cityJournal.save(l.getServer());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        if (st != null && st.job != null && !st.job.done()) st.job.cancel();
        st = null;
        roadJournal = null;
        cityJournal = null;
    }
}
