package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityParams;
import com.yourname.radaraddon.campaign.city.CitySiting;
import com.yourname.radaraddon.campaign.city.CityTerrain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * CITY-2 (PL-009 option B): with {@code /campaign config cities 1} each control zone gets one city site, scored a candidate at a
 * time from generator heights (no chunk is loaded or generated), then saved for good. A sited city is a road vertex
 * ({@link CampaignRoads#vertices}) whose apron is the city's disc, so the road stops at the city edge and other roads go round it.
 * Nothing is built yet (CITY-3).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class CampaignCities {
    static final int ZONES = CampaignRoadData.ZONES;
    /** One candidate scored every this many ticks (33 generator columns each, memoised). */
    static final int SCORE_EVERY = 10, GRID = 192;
    static final CityParams PARAMS = new CityParams();
    private static final List<int[]>[] CANDIDATES = newLists();
    private static final int[] NEXT = new int[ZONES];
    private static final double[] BEST = new double[ZONES];
    private static final int[][] BEST_AT = new int[ZONES][];
    /**
     * CITY-21 (user 11-04 "太小了 可能跑道就要300格 40宽", one capital per world): zone 0's town is the capital, radius
     * {@link CityParams#CAPITAL_RADIUS}, with the airport; when no site in the zone has room for it, a town like the others.
     */
    static final int CAPITAL_ZONE = 0;
    /** CITY-21: the test command's way in for a capital lies this far past its rim (inside the snapshot; CampaignCityBuild knows it by that). */
    static final int CAPITAL_WAY_IN = 6;
    private static final boolean[] NO_CAPITAL = new boolean[ZONES];

    private CampaignCities() {}

    @SuppressWarnings("unchecked")
    private static List<int[]>[] newLists() {
        return new List[ZONES];
    }

    static boolean enabled(CampaignSavedData d) {
        return d.initialized && d.config.get("cities") > 0;
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!CampaignProtection.active(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!enabled(d) || d.regions.size() != ZONES) return;
        CampaignCityData cd = CampaignCityData.get(l);
        for (int zone = 0; zone < ZONES; zone++) if (JOB[zone] != null) searchStep(l, cd, zone);   // CITY-21: the test command's search, every tick
        if (l.getGameTime() % SCORE_EVERY != 0) return;
        for (int zone = 0; zone < ZONES; zone++) {
            if (cd.sited(zone) || HOLD[zone] || JOB[zone] != null) continue;          // CITY-21: no automatic site while the command's capital is looked for
            site(l, d, cd, zone);
            break;    // one zone, one candidate per call
        }
    }

    /** CITY-3: preparation and construction every tick (blocks per tick from config city_blocks_tick, shared by the zones). */
    @SubscribeEvent
    public static void build(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l) || l.dimension() != Level.OVERWORLD) return;
        if (!CampaignProtection.active(l)) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!d.initialized || d.regions.size() != ZONES) return;
        CampaignCityData cd = CampaignCityData.get(l);
        int budget = (int) Math.max(1, d.config.get("city_blocks_tick"));
        for (int k = 0; k < ZONES && budget > 0; k++) {
            int zone = (int) ((l.getGameTime() + k) % ZONES);
            if (!enabled(d) && !CampaignCityBuild.undoing(zone)) continue;   // cities off: nothing is prepared or built (undo still runs)
            budget -= CampaignCityBuild.tick(l, d, cd, zone, budget);
        }
        if (enabled(d) && l.getGameTime() % 20 == 0) CampaignCityAnnounce.tick(l, cd);   // CITY-11: the town's name on entering it
    }

    @SubscribeEvent
    public static void save(net.minecraftforge.event.level.LevelEvent.Save e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) CampaignCityBuild.save(l);
    }

    /** /campaign cities status | undo <zone> | capital [zone] (OP). */
    static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> node() {
        return net.minecraft.commands.Commands.literal("cities").requires(s -> s.hasPermission(2))
            .then(net.minecraft.commands.Commands.literal("status").executes(c -> { for (String line : CampaignCityBuild.status(c.getSource().getServer().overworld(), c.getSource().getPosition()).split("\n")) c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false); return 1; }))
            .then(net.minecraft.commands.Commands.literal("undo").then(net.minecraft.commands.Commands.argument("zone", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                .executes(c -> { String r = CampaignCityBuild.undo(c.getSource().getServer().overworld(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "zone")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })))
            .then(net.minecraft.commands.Commands.literal("capital")
                .executes(c -> { String r = capital(c.getSource(), CAPITAL_ZONE); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })
                .then(net.minecraft.commands.Commands.argument("zone", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                    .executes(c -> { String r = capital(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "zone")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })));
    }

    /**
     * CITY-21 (user 11-04 "然后需要加一个测试指令是能必定刷出来一个首都", then "你这我就只能看到个有人就开始 等半天还是这个 你让我看什么"):
     * /campaign cities capital [zone] (OP, test). The zone's town (zone 0 unless given) becomes a capital - radius
     * {@link CityParams#CAPITAL_RADIUS}, with the airport - near where the command is run: {@link CitySiting#capitalSite} on the
     * planner's thread from the generator's heights (no chunk loaded, the server's ticks untouched) - the driest, flattest centre within
     * CitySiting.CAPITAL_SEARCH whose airport fits, nearer first on a tie; its way in past the rim where the player faces, so it needs no
     * built road. A plan that still comes out empty or without its airport is given up and the search run again round the same spot
     * clear of it, up to CAPITAL_TRIES times; no automatic site is chosen for the zone meanwhile (it was: a failed test capital went to
     * the zone's best site 15 000 blocks away and nothing told the player). The player is told in chat where it went, when its
     * preparation starts, when it is planned and why a place failed. Refused while a town stands, is being built or is being removed
     * there (undo it first, wait for the removal).
     */
    static String capital(net.minecraft.commands.CommandSourceStack src, int zone) {
        ServerLevel l = src.getServer().overworld();
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!enabled(d) || d.regions.size() != ZONES) return "战役城镇未开启（先 /campaign config cities 1）";
        CampaignCityData cd = CampaignCityData.get(l);
        int st = cd.state[zone];
        if (CampaignCityBuild.undoing(zone)) return "区 " + zone + " 的城镇正在拆除，拆完再试";
        if (st == CampaignCityData.BUILDING || st == CampaignCityData.BUILT)
            return "区 " + zone + " 已有城镇（" + CampaignCityData.STATES[st] + "），先 /campaign cities undo " + zone + "，拆完再试";
        int x = (int) Math.floor(src.getPosition().x), z = (int) Math.floor(src.getPosition().z);
        CAPITAL_BY[zone] = src.getEntity() != null ? src.getEntity().getUUID() : null;
        CAPITAL_TRIED[zone] = 0;
        HOLD[zone] = true;
        startSearch(l, cd, zone, x, z, src.getRotation().y);
        RadarAddonMod.LOGGER.info("Campaign cities: zone {} capital looked for by command round {},{}", zone, x, z);
        return "区 " + zone + "：正在你周围 " + CitySiting.CAPITAL_SEARCH + " 格内找放得下首都和机场的干燥平地（后台算，一般不到一分钟），找到后会在聊天栏告诉你";
    }

    static final int CAPITAL_TRIES = 6;

    /** CITY-21: a test command's search for a capital's site, on the planner's thread (runtime only). */
    private static final class CapitalJob {
        final int px, pz;
        final float yaw;
        final CitySiting.CapitalSearch progress = new CitySiting.CapitalSearch();
        java.util.concurrent.CompletableFuture<int[]> future;

        CapitalJob(int px, int pz, float yaw) {
            this.px = px; this.pz = pz; this.yaw = yaw;
        }
    }

    private static final CapitalJob[] JOB = new CapitalJob[ZONES];
    private static final java.util.UUID[] CAPITAL_BY = new java.util.UUID[ZONES];
    private static final int[] CAPITAL_TRIED = new int[ZONES];
    private static final int[][] CAPITAL_FROM = new int[ZONES][];
    private static final float[] CAPITAL_YAW = new float[ZONES];
    /** Zones whose automatic siting waits for the test command (until the server stops). */
    private static final boolean[] HOLD = new boolean[ZONES];

    /** CITY-21: the test capital's way in from its centre, {dx, dz}: just past the rim where the player faced (inside the snapshot). */
    private static int[] wayIn(float yaw) {
        double a = Math.toRadians(yaw);
        int out = CityParams.CAPITAL_RADIUS + CAPITAL_WAY_IN;
        return new int[]{(int) Math.round(-Math.sin(a) * out), (int) Math.round(Math.cos(a) * out)};
    }

    private static void startSearch(ServerLevel l, CampaignCityData cd, int zone, int x, int z, float yaw) {
        CAPITAL_FROM[zone] = new int[]{x, z};
        CAPITAL_YAW[zone] = yaw;
        if (JOB[zone] != null) JOB[zone].progress.cancel = true;
        CapitalJob j = new CapitalJob(x, z, yaw);
        CityParams p = PARAMS.copy();                       // as CampaignCityBuild plans it
        p.radius = CityParams.CAPITAL_RADIUS;
        p.province = zone;
        p.capital = true;
        CityTerrain t = genTerrain(l);
        int[] failed = cd.rejected[zone].clone(), w = wayIn(yaw);
        double entry = Math.atan2(w[1], w[0]);
        j.future = java.util.concurrent.CompletableFuture.supplyAsync(() -> CitySiting.capitalSite(t, p, x, z, entry, failed, j.progress), CampaignCityBuild.pool());
        JOB[zone] = j;
    }

    /** "Searching: stage k/n" while the test command's search runs, else null. */
    static String searching(int zone) {
        CapitalJob j = JOB[zone];
        if (j == null) return null;
        CitySiting.CapitalSearch s = j.progress;
        return (s.stage == 1 ? "正在找首都选址：看地面 " : "正在找首都选址：试机场位置 ") + s.done + "/" + s.total;
    }

    static boolean held(int zone) {
        return HOLD[zone];
    }

    /** CITY-21: the test command's search done: the capital sited where it found room, or the player told there is none. */
    private static void searchStep(ServerLevel l, CampaignCityData cd, int zone) {
        CapitalJob j = JOB[zone];
        if (!j.future.isDone()) return;
        JOB[zone] = null;
        int[] pick;
        try {
            pick = j.future.get();
        } catch (Exception ex) {
            RadarAddonMod.LOGGER.warn("Campaign cities: zone {} capital search failed", zone, ex);
            tell(l, zone, "找首都选址时出错（" + ex.getCause() + "），见服务器日志");
            return;
        }
        if (pick == null) {
            tell(l, zone, "你周围 " + CitySiting.CAPITAL_SEARCH + " 格内找不到放得下首都和机场的干燥平地（水太多或太陡；机场要一块约 330×126、起伏不到 20 格的干地）。"
                    + "换一块开阔平原再执行 /campaign cities capital");
            return;
        }
        int x = pick[0], z = pick[1];
        int[] w = wayIn(j.yaw);
        int ex = x + w[0], ez = z + w[1];
        CityTerrain t = terrain(l);
        cd.resite(zone, x, z, CityParams.CAPITAL_RADIUS, l.getSeed() ^ (0xC17L * (zone + 1)), ex, t.ground(ex, ez), ez);
        CANDIDATES[zone] = null; NEXT[zone] = 0; BEST[zone] = 0; BEST_AT[zone] = null;
        CampaignCityBuild.forced(l, zone);
        RadarAddonMod.LOGGER.info("Campaign cities: zone {} capital sited by command at {},{} radius {} (fit {}), way in at {},{}", zone, x, z, CityParams.CAPITAL_RADIUS, pick[2] / 10.0, ex, ez);
        tell(l, zone, "首都选址在 " + x + "," + z + "（离你开始找的地方 " + (int) Math.hypot(x - j.px, z - j.pz) + " 格，地面起伏约 " + pick[2] / 10.0
                + " 格，机场放得下），半径 " + CityParams.CAPITAL_RADIUS + "。人在中心 " + (CityParams.CAPITAL_RADIUS + CampaignCityBuild.NEAR) + " 格内就开始准备，/campaign cities status 看进度");
    }

    /** CITY-21: a test capital's plan failed at x, z (the site is already rejected): the next place near the same spot, or give up. */
    static void capitalFailed(ServerLevel l, int zone, int x, int z, String why) {
        int tried = ++CAPITAL_TRIED[zone];
        int[] from = CAPITAL_FROM[zone];
        if (from != null && tried < CAPITAL_TRIES) {
            tell(l, zone, "首都在 " + x + "," + z + " 没建成：" + why + "。在附近换个地方再试（第 " + (tried + 1) + "/" + CAPITAL_TRIES + " 次）");
            startSearch(l, CampaignCityData.get(l), zone, from[0], from[1], CAPITAL_YAW[zone]);
        } else {
            tell(l, zone, "首都在 " + x + "," + z + " 没建成：" + why + "。这一带试了 " + tried + " 处都不行，换一块开阔平地再执行 /campaign cities capital（这个区暂不自动选址）");
        }
    }

    /** CITY-21: tells the player who ran the test command (if online), and the log. */
    static void tell(ServerLevel l, int zone, String msg) {
        RadarAddonMod.LOGGER.info("Campaign cities: zone {}: {}", zone, msg);
        java.util.UUID by = CAPITAL_BY[zone];
        net.minecraft.server.level.ServerPlayer p = by == null ? null : l.getServer().getPlayerList().getPlayer(by);
        if (p != null) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[首都] " + msg));
    }

    private static void site(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone) {
        long seed = l.getSeed() ^ (0xC17L * (zone + 1));
        boolean capital = zone == CAPITAL_ZONE && !NO_CAPITAL[zone];
        int radius = capital ? CityParams.CAPITAL_RADIUS : PARAMS.radius;
        if (CANDIDATES[zone] == null) {
            CampaignRegion r = d.regions.get(zone);
            int room = capital ? CityParams.CAPITAL_RADIUS : (int) Math.ceil(PARAMS.radius * CitySiting.MAX_GROWTH);   // CITY-8: room for a larger town
            CANDIDATES[zone] = CitySiting.candidates(r.x, r.z, avoid(l, d, zone), room, GRID, seed, false);
            NEXT[zone] = 0;
            BEST[zone] = Double.MAX_VALUE;
            BEST_AT[zone] = null;
        }
        List<int[]> c = CANDIDATES[zone];
        if (NEXT[zone] < c.size()) {
            int[] q = c.get(NEXT[zone]++);
            double s = CitySiting.score(terrain(l), q[0], q[1], radius);
            if (!Double.isNaN(s) && s < BEST[zone] && CampaignTerrain.protectedArea(l, q[0], q[1]) == false) { BEST[zone] = s; BEST_AT[zone] = q; }
            return;
        }
        if (BEST_AT[zone] == null) {
            if (capital) {
                RadarAddonMod.LOGGER.info("Campaign cities: zone {} has no room for the capital among {} candidates; a town like the others", zone, c.size());
                NO_CAPITAL[zone] = true;
                CANDIDATES[zone] = null;
                return;
            }
            if (NEXT[zone] == c.size()) { RadarAddonMod.LOGGER.info("Campaign cities: zone {} has no usable city site among {} candidates", zone, c.size()); NEXT[zone]++; }
            return;
        }
        cd.x[zone] = BEST_AT[zone][0];
        cd.z[zone] = BEST_AT[zone][1];
        cd.radius[zone] = capital ? CityParams.CAPITAL_RADIUS : CitySiting.radius(terrain(l), cd.x[zone], cd.z[zone], PARAMS.radius);   // CITY-8: larger on water and hills
        cd.seed[zone] = seed;
        cd.state[zone] = CampaignCityData.SITED;
        cd.setDirty();
        CANDIDATES[zone] = null;
        RadarAddonMod.LOGGER.info("Campaign cities: zone {} {} sited at {},{} radius {} (score {}, {} candidates)", zone, capital ? "capital" : "city", cd.x[zone], cd.z[zone], cd.radius[zone], String.format("%.1f", BEST[zone]), c.size());
    }

    /** No-go discs for a city: campaign nodes with their spacing, the zone's exclusions and ruins. */
    static List<double[]> avoid(ServerLevel l, CampaignSavedData d, int zone) {
        List<double[]> out = new ArrayList<>();
        for (CampaignNode n : d.nodes.values()) if (!n.disabled && Double.isFinite(n.pos.lengthSqr())) out.add(new double[]{n.pos.x, n.pos.z, 600});
        CampaignRegion r = d.regions.get(zone);
        for (var h : r.exclusions) out.add(new double[]{h.x, h.z, h.y});
        for (var ruin : d.ruins) out.add(new double[]{ruin.x, ruin.z, ruin.y});
        int[] rej = CampaignCityData.get(l).rejected[zone];   // RD-5: sites whose plan came out empty
        for (int i = 0; i + 1 < rej.length; i += 2) out.add(new double[]{rej[i], rej[i + 1], PARAMS.radius * 2.0});
        return out;
    }

    /** Generator heights: ground = ocean floor, water where the surface stands above it. */
    static CityTerrain terrain(ServerLevel l) {
        return new CityTerrain() {
            @Override public int ground(int x, int z) { return CampaignTerrain.genHeight(l, x, z, Heightmap.Types.OCEAN_FLOOR_WG) - 1; }
            @Override public int water(int x, int z) {
                int floor = CampaignTerrain.genHeight(l, x, z, Heightmap.Types.OCEAN_FLOOR_WG), top = CampaignTerrain.genHeight(l, x, z, Heightmap.Types.WORLD_SURFACE_WG);
                return top > floor ? top - 1 : Integer.MIN_VALUE;
            }
            @Override public int seaLevel() { return l.getSeaLevel(); }
        };
    }

    /**
     * CITY-21: the generator's heights for a search on the town planner's thread (the capital test command's): its own memo on the same
     * 4-block grid as the shared one (that is the server thread's), read at each cell's corner. The generator's base heights are what
     * world generation itself asks for off the server thread (structures' footing).
     */
    static CityTerrain genTerrain(ServerLevel l) {
        java.util.HashMap<Long, Integer> memo = new java.util.HashMap<>();
        java.util.function.IntBinaryOperator floor = (x, z) -> memo.computeIfAbsent(((long) (x >> 2) << 32) ^ ((z >> 2) & 0xFFFFFFFFL),
                k -> CampaignTerrain.genRaw(l, x & ~3, z & ~3, Heightmap.Types.OCEAN_FLOOR_WG));
        java.util.function.IntBinaryOperator top = (x, z) -> memo.computeIfAbsent(((long) (x >> 2) << 32) ^ ((z >> 2) & 0xFFFFFFFFL) ^ (1L << 62),
                k -> CampaignTerrain.genRaw(l, x & ~3, z & ~3, Heightmap.Types.WORLD_SURFACE_WG));
        return new CityTerrain() {
            @Override public int ground(int x, int z) { return floor.applyAsInt(x, z) - 1; }
            @Override public int water(int x, int z) {
                int f = floor.applyAsInt(x, z), t = top.applyAsInt(x, z);
                return t > f ? t - 1 : Integer.MIN_VALUE;
            }
            @Override public int seaLevel() { return l.getSeaLevel(); }
        };
    }

    /** Road vertex id of a zone's city. */
    static final int CITY_ID = 9000;

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        for (int z = 0; z < ZONES; z++) { CANDIDATES[z] = null; NEXT[z] = 0; BEST[z] = 0; BEST_AT[z] = null; NO_CAPITAL[z] = false; if (JOB[z] != null) JOB[z].progress.cancel = true; JOB[z] = null; HOLD[z] = false; CAPITAL_BY[z] = null; CAPITAL_FROM[z] = null; }
        CampaignCityBuild.clear();
    }
}
