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
    static final int CAPITAL_WAY_IN = CitySiting.CAPITAL_WAY_IN;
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
        if (JOB != null) { searchStep(l, cd); return; }       // CITY-21: the test command's search; no automatic site meanwhile
        if (l.getGameTime() % SCORE_EVERY != 0) return;
        for (int zone = 0; zone < ZONES; zone++) {
            if (cd.sited(zone) || HOLD[zone]) continue;                                // CITY-21: not where the command's capital failed for good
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
                .executes(c -> { String r = capital(c.getSource(), -1); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })
                .then(net.minecraft.commands.Commands.argument("zone", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                    .executes(c -> { String r = capital(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "zone")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })));
    }

    /**
     * CITY-21 (user 11-04 "然后需要加一个测试指令是能必定刷出来一个首都", then "你这我就只能看到个有人就开始 等半天还是这个 你让我看什么" and
     * "条件太苛刻了 你要么一个指令 然后就在四个控制区里面找哪里可以生成首都 或者 主动修改地形成复合要求的样子并适应地形"): /campaign cities
     * capital [zone] (OP, test). A capital - radius {@link CityParams#CAPITAL_RADIUS}, with the airport - goes where
     * {@link CitySiting#capitalSite} finds room for it and its airport (the ground levelled as hard as the plan may), worked out on the
     * planner's thread from the generator's heights (no chunk loaded, the server's ticks untouched): round the player first, then
     * anywhere in the four zones (or only the zone given). The zone it lands in has the capital; another zone's capital that is only
     * sited goes back to choosing a town's site. Its way in past the rim where the player faces (or the gentlest dry way), so it needs
     * no built road. A plan that still comes out empty or without its airport is given up and the search run again clear of it, up
     * to CAPITAL_TRIES times; no automatic site is chosen meanwhile. The player is told in chat where it went (with a teleport to
     * click), when its preparation starts, when it is planned and why a place failed. Refused while a capital stands or is built.
     */
    static String capital(net.minecraft.commands.CommandSourceStack src, int only) {
        ServerLevel l = src.getServer().overworld();
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!enabled(d) || d.regions.size() != ZONES) return "战役城镇未开启（先 /campaign config cities 1）";
        CampaignCityData cd = CampaignCityData.get(l);
        for (int z = 0; z < ZONES; z++)
            if ((cd.state[z] == CampaignCityData.BUILDING || cd.state[z] == CampaignCityData.BUILT) && cd.radius[z] >= CityParams.CAPITAL_RADIUS)
                return "区 " + z + " 已有首都（" + CampaignCityData.STATES[cd.state[z]] + "），先 /campaign cities undo " + z + "，拆完再试";
        if (only >= 0) {
            if (CampaignCityBuild.undoing(only)) return "区 " + only + " 的城镇正在拆除，拆完再试";
            int st = cd.state[only];
            if (st == CampaignCityData.BUILDING || st == CampaignCityData.BUILT)
                return "区 " + only + " 已有城镇（" + CampaignCityData.STATES[st] + "），先 /campaign cities undo " + only + "，拆完再试";
        } else if (usable(cd).length == 0) return "四个区都有城镇在建或已建成，先 undo 一个区再试";
        int x = (int) Math.floor(src.getPosition().x), z = (int) Math.floor(src.getPosition().z);
        CAPITAL_BY = src.getEntity() != null ? src.getEntity().getUUID() : null;
        CAPITAL_TRIED = 0;
        CAPITAL_ONLY = only;
        java.util.Arrays.fill(HOLD, false);
        startSearch(l, d, cd, x, z, src.getRotation().y);
        RadarAddonMod.LOGGER.info("Campaign cities: capital looked for by command round {},{} (zone {})", x, z, only < 0 ? "any" : only);
        return "正在找放得下首都和机场的地方：先找你周围 " + CitySiting.CAPITAL_SEARCH + " 格，没有就找" + (only < 0 ? "四个区" : "区 " + only + " 全区")
                + "（后台算，一般一分钟内），找到后在聊天栏告诉你，可点击传送过去";
    }

    static final int CAPITAL_TRIES = 6;
    /** CITY-21 §11: a test capital with fewer houses is tried elsewhere (but the last try keeps what it gets). */
    static final int CAPITAL_MIN_HOUSES = 50;

    /** CITY-21 §11: the test command may still try another place after this one. */
    static boolean capitalTriesLeft() {
        return CAPITAL_FROM != null && CAPITAL_TRIED + 1 < CAPITAL_TRIES;
    }

    /** CITY-21: the test command's search for a capital's site, on the planner's thread (runtime only; one at a time). */
    private static final class CapitalJob {
        final int px, pz;
        final float yaw;
        final CitySiting.CapitalSearch progress = new CitySiting.CapitalSearch();
        java.util.concurrent.CompletableFuture<int[]> future;
        final long started = System.nanoTime();
        long told = started;

        CapitalJob(int px, int pz, float yaw) {
            this.px = px; this.pz = pz; this.yaw = yaw;
        }
    }

    private static CapitalJob JOB;
    private static java.util.UUID CAPITAL_BY;
    private static int CAPITAL_TRIED, CAPITAL_ONLY = -1;
    private static int[] CAPITAL_FROM;
    private static float CAPITAL_YAW;
    /** Zones whose automatic siting waits for the test command (until the server stops): where its capital failed for good. */
    private static final boolean[] HOLD = new boolean[ZONES];

    /** Zones where a capital may go: no town standing, being built or being removed. */
    private static int[] usable(CampaignCityData cd) {
        return java.util.stream.IntStream.range(0, ZONES).filter(z -> cd.state[z] != CampaignCityData.BUILDING && cd.state[z] != CampaignCityData.BUILT
                && !CampaignCityBuild.undoing(z)).toArray();
    }

    private static void startSearch(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int x, int z, float yaw) {
        CAPITAL_FROM = new int[]{x, z};
        CAPITAL_YAW = yaw;
        if (JOB != null) JOB.progress.cancel = true;
        CapitalJob j = new CapitalJob(x, z, yaw);
        CityParams p = PARAMS.copy();                       // as CampaignCityBuild plans it
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        CityTerrain t = genTerrain(l);
        double[][] zx = new double[ZONES][], zz = new double[ZONES][];
        boolean[] ok = new boolean[ZONES];
        List<List<double[]>> avoid = new ArrayList<>();
        List<double[]> keep = new ArrayList<>();             // as the automatic siting: not by the spawn or a bed (CampaignTerrain.protectedArea)
        keep.add(new double[]{l.getSharedSpawnPos().getX(), l.getSharedSpawnPos().getZ(), 3000});
        for (var pl : l.getServer().getPlayerList().getPlayers()) {
            var bed = pl.getRespawnPosition();
            if (bed != null && pl.getRespawnDimension() == l.dimension()) keep.add(new double[]{bed.getX(), bed.getZ(), 2000});
        }
        int[] failed = new int[0];
        for (int k = 0; k < ZONES; k++) {
            CampaignRegion r = d.regions.get(k);
            zx[k] = r.x.clone(); zz[k] = r.z.clone();
            List<double[]> a = avoid(l, d, k);
            a.addAll(keep);
            avoid.add(a);
            int[] rej = cd.rejected[k], f = java.util.Arrays.copyOf(failed, failed.length + rej.length);
            System.arraycopy(rej, 0, f, failed.length, rej.length);
            failed = f;
        }
        for (int k : usable(cd)) ok[k] = true;
        int[] fails = failed, only = {CAPITAL_ONLY};
        double prefer = Math.toRadians(yaw) + Math.PI / 2;    // the facing as atan2(dz, dx): (-sin yaw, cos yaw)
        j.future = java.util.concurrent.CompletableFuture.supplyAsync(() -> CitySiting.capitalSite(t, p, x, z, prefer, zx, zz, ok, avoid, only[0], fails, j.progress), CampaignCityBuild.pool());
        JOB = j;
    }

    /** What the test command's search is doing while it runs, else null. */
    static String searching() {
        CapitalJob j = JOB;
        if (j == null) return null;
        CitySiting.CapitalSearch s = j.progress;
        String[] what = {"", "看你周围的地面", "在你周围试机场位置", "看各区的地面", "在各区试机场位置",
                "没有现成的地方，准备在你周围改地形", "准备在各区改地形", "在你周围算改地形的土方", "在各区算改地形的土方"};
        return "正在找首都选址：" + what[Math.max(1, Math.min(8, s.stage))] + " " + s.done.get() + "/" + s.total;
    }

    static boolean held(int zone) {
        return HOLD[zone];
    }

    /** CITY-21: the test command's search done: the capital sited where it found room, or the player told there is none. */
    private static void searchStep(ServerLevel l, CampaignCityData cd) {
        CapitalJob j = JOB;
        if (!j.future.isDone()) {                                // CITY-21 §11: where it is, every half minute (a hard search takes minutes)
            long now = System.nanoTime();
            if (now - j.told > 30_000_000_000L) { j.told = now; tell(l, -1, searching() + "（已 " + (now - j.started) / 1_000_000_000L + " 秒）"); }
            return;
        }
        JOB = null;
        int[] pick;
        try {
            pick = j.future.get();
        } catch (Exception ex) {
            RadarAddonMod.LOGGER.warn("Campaign cities: the capital search failed", ex);
            tell(l, -1, "找首都选址时出错（" + ex.getCause() + "），见服务器日志");
            return;
        }
        if (pick == null) {
            tell(l, -1, "你周围和" + (CAPITAL_ONLY < 0 ? "四个区" : "区 " + CAPITAL_ONLY) + "里连改地形的地方都没有（城中心和进城的路至少要在干地上），把 latest.log 发给开发者");
            return;
        }
        int x = pick[0], z = pick[1], zone = pick[3], ex = x + pick[4], ez = z + pick[5];
        if (cd.state[zone] == CampaignCityData.BUILDING || cd.state[zone] == CampaignCityData.BUILT || CampaignCityBuild.undoing(zone)) {
            tell(l, zone, "选好的区 " + zone + " 这期间有了城镇，重新执行 /campaign cities capital");
            return;
        }
        for (int k = 0; k < ZONES; k++)                      // one capital: another zone's that is only sited chooses a town's site again
            if (k != zone && cd.state[k] == CampaignCityData.SITED && cd.radius[k] >= CityParams.CAPITAL_RADIUS) {
                RadarAddonMod.LOGGER.info("Campaign cities: zone {} capital site at {},{} given up for the command's in zone {}", k, cd.x[k], cd.z[k], zone);
                CampaignCityBuild.drop(l, k);
                cd.unsite(k);
            }
        CityTerrain t = terrain(l);
        cd.resite(zone, x, z, CityParams.CAPITAL_RADIUS, l.getSeed() ^ (0xC17L * (zone + 1)), ex, t.ground(ex, ez), ez);
        for (int k = 0; k < ZONES; k++) { CANDIDATES[k] = null; NEXT[k] = 0; BEST[k] = 0; BEST_AT[k] = null; NO_CAPITAL[k] = false; }
        CampaignCityBuild.forced(l, zone);
        int dist = (int) Math.hypot(x - j.px, z - j.pz), y = t.ground(x, z) + 1;
        RadarAddonMod.LOGGER.info("Campaign cities: zone {} capital sited by command at {},{} radius {} (fit {}), way in at {},{}, {} from the player", zone, x, z, CityParams.CAPITAL_RADIUS, pick[2] / 10.0, ex, ez, dist);
        String msg = "首都选在区 " + zone + " 的 " + x + "," + z + "（离你 " + dist + " 格" + (pick[6] == 1 ? "" : "，你周围放不下")
                + (pick[7] == 1 ? "；附近没有现成的平地，会改地形给机场平出一块场地，土方约 " + (pick[8] >= 10000 ? pick[8] / 10000 + " 万" : pick[8] + " ") + "方块，四周修成能走的坡" : "，机场放得下") + "），半径 " + CityParams.CAPITAL_RADIUS
                + "。人到中心 " + (CityParams.CAPITAL_RADIUS + CampaignCityBuild.NEAR) + " 格内就开始准备，/campaign cities status 看进度 ";
        RadarAddonMod.LOGGER.info("Campaign cities: zone {}: {}", zone, msg);
        net.minecraft.server.level.ServerPlayer p = CAPITAL_BY == null ? null : l.getServer().getPlayerList().getPlayer(CAPITAL_BY);
        if (p != null) {
            String tp = "/tp @s " + x + " " + y + " " + z;
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[首都] " + msg).append(net.minecraft.network.chat.Component.literal("[点这里传送到中心]")
                    .withStyle(st -> st.withColor(net.minecraft.ChatFormatting.AQUA).withUnderlined(true)
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, tp))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, net.minecraft.network.chat.Component.literal(tp))))));
        }
    }

    /** CITY-21: a test capital's plan failed at x, z (the site is already rejected): the search again clear of it, or give up. */
    static void capitalFailed(ServerLevel l, int zone, int x, int z, String why) {
        int tried = ++CAPITAL_TRIED;
        int[] from = CAPITAL_FROM;
        if (from != null && tried < CAPITAL_TRIES) {
            tell(l, zone, "首都在 " + x + "," + z + " 没建成：" + why + "。换个地方再试（第 " + (tried + 1) + "/" + CAPITAL_TRIES + " 次）");
            startSearch(l, CampaignSavedData.get(l), CampaignCityData.get(l), from[0], from[1], CAPITAL_YAW);
        } else {
            HOLD[zone] = true;
            tell(l, zone, "首都在 " + x + "," + z + " 没建成：" + why + "。已经试了 " + tried + " 处都不行，区 " + zone + " 暂不自动选址；把规划日志发给开发者");
        }
    }

    /** CITY-21: tells the player who ran the test command (if online), and the log. */
    static void tell(ServerLevel l, int zone, String msg) {
        RadarAddonMod.LOGGER.info("Campaign cities: zone {}: {}", zone, msg);
        java.util.UUID by = CAPITAL_BY;
        net.minecraft.server.level.ServerPlayer p = by == null ? null : l.getServer().getPlayerList().getPlayer(by);
        if (p != null) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[首都] " + msg));
    }

    private static void site(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone) {
        long seed = l.getSeed() ^ (0xC17L * (zone + 1));
        boolean capital = zone == CAPITAL_ZONE && !NO_CAPITAL[zone] && !capitalElsewhere(cd, zone);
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

    /** CITY-21 §10: another zone has the capital (the test command put it there): sited, being built or standing. */
    private static boolean capitalElsewhere(CampaignCityData cd, int zone) {
        for (int k = 0; k < ZONES; k++)
            if (k != zone && cd.radius[k] >= CityParams.CAPITAL_RADIUS && (cd.state[k] == CampaignCityData.SITED || cd.state[k] == CampaignCityData.BUILDING
                    || cd.state[k] == CampaignCityData.BUILT)) return true;
        return false;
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
     * CITY-21: the generator's heights for a search off the server thread (the capital test command's, on its own few threads,
     * CitySiting.THREADS): its own memo on an 8-block grid (SEARCH_GRID; the shared one is the server thread's), read at each cell's
     * corner. The generator's base heights are what world generation itself asks for off the server thread, from several threads.
     */
    static CityTerrain genTerrain(ServerLevel l) {
        java.util.concurrent.ConcurrentHashMap<Long, Integer> memo = new java.util.concurrent.ConcurrentHashMap<>();   // the search reads it from several threads
        java.util.function.IntBinaryOperator floor = (x, z) -> gen(l, memo, x, z, Heightmap.Types.OCEAN_FLOOR_WG, 0);
        java.util.function.IntBinaryOperator top = (x, z) -> gen(l, memo, x, z, Heightmap.Types.WORLD_SURFACE_WG, 1L << 62);
        return new CityTerrain() {
            @Override public int ground(int x, int z) { return floor.applyAsInt(x, z) - 1; }
            @Override public int water(int x, int z) {
                int f = floor.applyAsInt(x, z), t = top.applyAsInt(x, z);
                return t > f ? t - 1 : Integer.MIN_VALUE;
            }
            @Override public int seaLevel() { return l.getSeaLevel(); }
        };
    }

    /**
     * CITY-21 §11: the search's memo grid, 1 << SEARCH_GRID blocks (8: a generator height costs about a millisecond, a search reads
     * tens of thousands; the plan reads every column of its snapshot anyway, and a place that misses is tried again).
     */
    static final int SEARCH_GRID = 3;

    /** One generator height of the search's memo (looked up, else read and kept: no lock held over the generator). */
    private static int gen(ServerLevel l, java.util.concurrent.ConcurrentHashMap<Long, Integer> memo, int x, int z, Heightmap.Types type, long tag) {
        long k = ((long) (x >> SEARCH_GRID) << 32) ^ ((z >> SEARCH_GRID) & 0xFFFFFFFFL) ^ tag;
        Integer v = memo.get(k);
        if (v == null) {
            int m = ~((1 << SEARCH_GRID) - 1);
            v = CampaignTerrain.genRaw(l, x & m, z & m, type);
            memo.putIfAbsent(k, v);
        }
        return v;
    }

    /** Road vertex id of a zone's city. */
    static final int CITY_ID = 9000;

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        for (int z = 0; z < ZONES; z++) { CANDIDATES[z] = null; NEXT[z] = 0; BEST[z] = 0; BEST_AT[z] = null; NO_CAPITAL[z] = false; HOLD[z] = false; }
        if (JOB != null) JOB.progress.cancel = true;
        JOB = null; CAPITAL_BY = null; CAPITAL_FROM = null; CAPITAL_ONLY = -1;
        CampaignCityBuild.clear();
    }
}
