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

    /** /campaign cities status | undo <zone> (OP). */
    static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> node() {
        return net.minecraft.commands.Commands.literal("cities").requires(s -> s.hasPermission(2))
            .then(net.minecraft.commands.Commands.literal("status").executes(c -> { for (String line : CampaignCityBuild.status(c.getSource().getServer().overworld()).split("\n")) c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false); return 1; }))
            .then(net.minecraft.commands.Commands.literal("undo").then(net.minecraft.commands.Commands.argument("zone", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                .executes(c -> { String r = CampaignCityBuild.undo(c.getSource().getServer().overworld(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "zone")); c.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(r), true); return 1; })));
    }

    private static void site(ServerLevel l, CampaignSavedData d, CampaignCityData cd, int zone) {
        long seed = l.getSeed() ^ (0xC17L * (zone + 1));
        if (CANDIDATES[zone] == null) {
            CampaignRegion r = d.regions.get(zone);
            CANDIDATES[zone] = CitySiting.candidates(r.x, r.z, avoid(l, d, zone), (int) Math.ceil(PARAMS.radius * CitySiting.MAX_GROWTH), GRID, seed, false);   // CITY-8: room for a larger town
            NEXT[zone] = 0;
            BEST[zone] = Double.MAX_VALUE;
            BEST_AT[zone] = null;
        }
        List<int[]> c = CANDIDATES[zone];
        if (NEXT[zone] < c.size()) {
            int[] q = c.get(NEXT[zone]++);
            double s = CitySiting.score(terrain(l), q[0], q[1], PARAMS.radius);
            if (!Double.isNaN(s) && s < BEST[zone] && CampaignTerrain.protectedArea(l, q[0], q[1]) == false) { BEST[zone] = s; BEST_AT[zone] = q; }
            return;
        }
        if (BEST_AT[zone] == null) {
            if (NEXT[zone] == c.size()) { RadarAddonMod.LOGGER.info("Campaign cities: zone {} has no usable city site among {} candidates", zone, c.size()); NEXT[zone]++; }
            return;
        }
        cd.x[zone] = BEST_AT[zone][0];
        cd.z[zone] = BEST_AT[zone][1];
        cd.radius[zone] = CitySiting.radius(terrain(l), cd.x[zone], cd.z[zone], PARAMS.radius);   // CITY-8: larger on water and hills
        cd.seed[zone] = seed;
        cd.state[zone] = CampaignCityData.SITED;
        cd.setDirty();
        CANDIDATES[zone] = null;
        RadarAddonMod.LOGGER.info("Campaign cities: zone {} city sited at {},{} (score {}, {} candidates)", zone, cd.x[zone], cd.z[zone], String.format("%.1f", BEST[zone]), c.size());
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
        for (int z = 0; z < ZONES; z++) { CANDIDATES[z] = null; NEXT[z] = 0; BEST[z] = 0; BEST_AT[z] = null; }
        CampaignCityBuild.clear();
    }
}
