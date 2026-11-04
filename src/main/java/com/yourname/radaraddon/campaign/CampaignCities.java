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
        if (!CampaignProtection.active(l) || l.getGameTime() % SCORE_EVERY != 0) return;
        CampaignSavedData d = CampaignSavedData.get(l);
        if (!enabled(d) || d.regions.size() != ZONES) return;
        CampaignCityData cd = CampaignCityData.get(l);
        for (int zone = 0; zone < ZONES; zone++) {
            if (cd.sited(zone)) continue;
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
            .then(net.minecraft.commands.Commands.literal("status").executes(c -> { for (String line : CampaignCityBuild.status(c.getSource().getServer().overworld()).split("\n")) c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false); return 1; }))
            .then(net.minecraft.commands.Commands.literal("undo").then(net.minecraft.commands.Commands.argument("zone", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                .executes(c -> { String r = CampaignCityBuild.undo(c.getSource().getServer().overworld(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "zone")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })))
            .then(net.minecraft.commands.Commands.literal("capital")
                .executes(c -> { String r = capital(c.getSource(), CAPITAL_ZONE); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })
                .then(net.minecraft.commands.Commands.argument("zone", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                    .executes(c -> { String r = capital(c.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "zone")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })));
    }

    /**
     * CITY-21 (user 11-04 "然后需要加一个测试指令是能必定刷出来一个首都"): /campaign cities capital [zone] (OP, test). The zone's town
     * (zone 0 unless given) becomes a capital - radius {@link CityParams#CAPITAL_RADIUS}, with the airport - centred where the
     * command is run, sited at once with no candidate search; its way in lies just past the rim where the player faces, so it needs no
     * built road (a restart keeps it). Refused over water and while a town stands, is being built or is being removed there (undo it
     * first, wait for the removal). Preparation starts while a player is near, as for any town.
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
        CityTerrain t = terrain(l);
        if (t.wet(x, z)) return "脚下是水：首都的中心要在干地上";
        double yaw = Math.toRadians(src.getRotation().y);
        int out = CityParams.CAPITAL_RADIUS + CAPITAL_WAY_IN;        // the way in just past the rim, inside the snapshot
        int ex = x + (int) Math.round(-Math.sin(yaw) * out), ez = z + (int) Math.round(Math.cos(yaw) * out);
        cd.resite(zone, x, z, CityParams.CAPITAL_RADIUS, l.getSeed() ^ (0xC17L * (zone + 1)), ex, t.ground(ex, ez), ez);
        CANDIDATES[zone] = null; NEXT[zone] = 0; BEST[zone] = 0; BEST_AT[zone] = null;
        CampaignCityBuild.forced(l, zone);
        boolean wet = Double.isNaN(CitySiting.score(t, x, z, CityParams.CAPITAL_RADIUS));
        RadarAddonMod.LOGGER.info("Campaign cities: zone {} capital sited by command at {},{} radius {}, way in at {},{}", zone, x, z, CityParams.CAPITAL_RADIUS, ex, ez);
        return "区 " + zone + " 首都选址在 " + x + "," + z + "，半径 " + CityParams.CAPITAL_RADIUS + "，进城方向是你面对的方向"
            + (wet ? "（周围水多，机场可能放不下）" : "") + "；人在附近就开始准备，/campaign cities status 看进度";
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

    /** Road vertex id of a zone's city. */
    static final int CITY_ID = 9000;

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        for (int z = 0; z < ZONES; z++) { CANDIDATES[z] = null; NEXT[z] = 0; BEST[z] = 0; BEST_AT[z] = null; NO_CAPITAL[z] = false; }
        CampaignCityBuild.clear();
    }
}
