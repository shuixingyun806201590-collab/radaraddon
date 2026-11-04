import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/**
 * CITY-21 §11 (user 11-04 "你先跑几个测试和游戏模拟情况 包括极端环境"): /campaign cities capital simulated on the vanilla 1.20.1 generator,
 * offline, the game's way. For a world seed: the four zones as CampaignRuntime.initialize draws them (CityWorldSim); the player stood
 * in each kind of ground asked for (peaks, swamp, badlands, ocean, desert, ...: the first such biome found in the zones); from there
 * the command as CampaignCities runs it - CitySiting.capitalSite on the generator's heights (the spawn's 3000 kept clear; nodes and
 * ruins are not known offline), facing west - then the site's snapshot (CityHeights.span) read from the generator, planned with the
 * way in as the road's end (CampaignCityBuild), and a plan without its airport given up and the search run again clear of it, up to
 * six times (CampaignCities.capitalFailed). Each capital is checked as CityTerraformBench checks one (airport gates, banks walkable,
 * no water let in, banks kept). With -Dcity.blocks=dir its airport is written for tools/ai/mc-render.
 * Usage: java CityCapitalSim <seed> [kind,...]   (classpath: mapped.jar, its libraries, the compiled city classes and city-tests)
 */
public class CityCapitalSim {
    static NoiseBasedChunkGenerator gen;
    static RandomState rs;
    static BiomeSource biomes;
    static LevelHeightAccessor h = LevelHeightAccessor.create(-64, 384);

    static int ground(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs) - 1; }
    static int surface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, h, rs) - 1; }
    static String biome(int x, int z) {
        return biomes.getNoiseBiome(x >> 2, 64 >> 2, z >> 2, rs.sampler()).unwrapKey().map(k -> k.location().getPath()).orElse("?");
    }

    /** The generator's heights as CampaignCities.genTerrain reads them: memoised on the same 8-block grid. */
    static final class Gen implements CityTerrain {
        final Map<Long, int[]> memo = new ConcurrentHashMap<>();
        int[] at(int x, int z) {
            long k = ((long) (x >> 3) << 32) ^ ((z >> 3) & 0xFFFFFFFFL);   // CampaignCities.SEARCH_GRID
            int[] v = memo.get(k);
            if (v == null) {
                int gx = x & ~7, gz = z & ~7, g = CityCapitalSim.ground(gx, gz), s = CityCapitalSim.surface(gx, gz);
                v = new int[]{g, s > g ? s : Integer.MIN_VALUE};
                memo.putIfAbsent(k, v);
            }
            return v;
        }
        public int ground(int x, int z) { return at(x, z)[0]; }
        public int water(int x, int z) { return at(x, z)[1]; }
        public int seaLevel() { return 63; }
    }

    /** Kinds of ground the player may stand in, by the biomes that make them. */
    static final String[][] KINDS = {
            {"peaks", "jagged_peaks", "stony_peaks", "frozen_peaks"},
            {"slopes", "snowy_slopes", "windswept_hills", "windswept_gravelly_hills"},
            {"swamp", "swamp", "mangrove_swamp"},
            {"badlands", "badlands", "eroded_badlands", "wooded_badlands"},
            {"ocean", "ocean", "deep_ocean", "warm_ocean", "lukewarm_ocean", "cold_ocean"},
            {"river", "river"},
            {"desert", "desert"},
            {"jungle", "jungle", "bamboo_jungle"},
            {"plains", "plains"},
    };

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider p = VanillaRegistries.createLookup();
        Holder<NoiseGeneratorSettings> settings = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        biomes = MultiNoiseBiomeSource.createFromPreset(p.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        long world = Long.parseLong(a[0]);
        Set<String> only = a.length > 1 ? new HashSet<>(Arrays.asList(a[1].split(","))) : null;
        gen = new NoiseBasedChunkGenerator(biomes, settings);
        rs = RandomState.create(settings.value(), p.lookupOrThrow(Registries.NOISE), world);
        File blocks = System.getProperty("city.blocks") != null ? new File(System.getProperty("city.blocks")) : null;
        // the zones (CampaignRuntime.initialize, as CityWorldSim)
        Random r = new Random(world ^ 0x43414d504149474eL);
        double[][] zx = new double[4][12], zz = new double[4][12];
        for (int zone = 0; zone < 4; zone++) {
            double cx = (zone % 2 == 0 ? -1 : 1) * 10000, cz = (zone < 2 ? -1 : 1) * 10000;
            for (int i = 0; i < 12; i++) { double ang = i * Math.PI / 6, rad = 6200 + r.nextDouble() * 1600; zx[zone][i] = cx + Math.cos(ang) * rad; zz[zone][i] = cz + Math.sin(ang) * rad; }
        }
        // where each kind of ground is: a 256 grid over the zones, the first spot of each kind (zone 0 first)
        Map<String, int[]> spots = new LinkedHashMap<>();
        for (int zone = 0; zone < 4 && spots.size() < KINDS.length; zone++) {
            double cx = (zone % 2 == 0 ? -1 : 1) * 10000, cz = (zone < 2 ? -1 : 1) * 10000;
            for (int ring = 0; ring <= 6000 && spots.size() < KINDS.length; ring += 256)
                for (int k = 0; k < Math.max(1, ring / 64); k++) {
                    double ang = k * 2 * Math.PI / Math.max(1, ring / 64);
                    int x = (int) (cx + Math.cos(ang) * ring), z = (int) (cz + Math.sin(ang) * ring);
                    if (Math.hypot(x, z) < 3000) continue;
                    String b = biome(x, z);
                    for (String[] kind : KINDS) {
                        if (spots.containsKey(kind[0]) || only != null && !only.contains(kind[0])) continue;
                        for (int i = 1; i < kind.length; i++) if (b.equals(kind[i])) { spots.put(kind[0], new int[]{x, z, zone}); break; }
                    }
                }
        }
        List<String> rows = new ArrayList<>();
        Gen t = new Gen();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors()), job -> { Thread th = new Thread(job); th.setDaemon(true); return th; });
        for (Map.Entry<String, int[]> e : spots.entrySet()) {
            int px = e.getValue()[0], pz = e.getValue()[1];
            System.out.println("== " + e.getKey() + ": the player at " + px + "," + pz + " (zone " + e.getValue()[2] + ", " + biome(px, pz) + ", ground " + t.ground(px, pz) + (t.wet(px, pz) ? ", water " + t.water(px, pz) : "") + ")");
            rows.add(run(e.getKey(), px, pz, t, zx, zz, world, pool, blocks));
        }
        pool.shutdown();
        System.out.println();
        System.out.println("| ground | player at | tries | stage | site (from the player) | airport | earthwork | banks | houses | search s |");
        System.out.println("|---|---|---|---|---|---|---|---|---|---|");
        for (String row : rows) System.out.println(row);
        System.out.println("capital sim: failed=" + CityTerraformBench.failed + " (CityChecks gates failed=" + CityChecks.failed + ")");
        System.exit(CityTerraformBench.failed == 0 && CityChecks.failed == 0 ? 0 : 1);
    }

    static String run(String kind, int px, int pz, Gen t, double[][] zx, double[][] zz, long world, ExecutorService pool, File blocks) throws Exception {
        CityParams p = new CityParams();
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        List<List<double[]>> avoid = new ArrayList<>();
        for (int k = 0; k < 4; k++) avoid.add(List.of(new double[]{0, 0, 3000}));   // the spawn (taken at the origin)
        int[] failed = new int[0];
        double search = 0;
        for (int tries = 1; tries <= 6; tries++) {
            CitySiting.CapitalSearch prog = new CitySiting.CapitalSearch();
            long t0 = System.nanoTime();
            ScheduledExecutorService tick = Executors.newSingleThreadScheduledExecutor(job -> { Thread th = new Thread(job); th.setDaemon(true); return th; });
            tick.scheduleAtFixedRate(() -> System.out.printf("    searching %.0f s: stage %d, %d/%d, %d heights read%n", (System.nanoTime() - t0) / 1e9, prog.stage, prog.done.get(), prog.total, t.memo.size()), 30, 30, TimeUnit.SECONDS);
            int[] pick = CitySiting.capitalSite(t, p, px, pz, Math.PI, zx, zz, new boolean[]{true, true, true, true}, avoid, -1, failed, prog);
            tick.shutdownNow();
            search += (System.nanoTime() - t0) / 1e9;
            CityTerraformBench.check(pick != null, kind + ": the search finds a place for the capital (try " + tries + ", stage " + prog.stage + ")");
            if (pick == null) return "| " + kind + " | " + px + "," + pz + " | " + tries + " | none | - | - | - | - | - | " + String.format("%.1f", search) + " |";
            int x = pick[0], z = pick[1], zone = pick[3], ex = x + pick[4], ez = z + pick[5];
            p.province = zone;
            int size = CityHeights.span(p.radius), half = size / 2;
            CityHeights hts = new CityHeights(x - half, z - half, size, 63);
            short[] g = new short[size * size], w = new short[size * size];
            List<Future<?>> fs = new ArrayList<>();
            for (int i0 = 0; i0 < size; i0++) {
                final int i = i0;
                fs.add(pool.submit(() -> {
                    for (int j = 0; j < size; j++) {
                        int gx = x - half + i, gz = z - half + j, gg = ground(gx, gz), su = surface(gx, gz);
                        g[i * size + j] = (short) gg;
                        w[i * size + j] = su > gg ? (short) su : Short.MIN_VALUE;
                    }
                }));
            }
            for (Future<?> f : fs) f.get();
            for (int i = 0; i < size; i++) for (int j = 0; j < size; j++) hts.set(x - half + i, z - half + j, g[i * size + j], w[i * size + j] == Short.MIN_VALUE ? Integer.MIN_VALUE : w[i * size + j]);
            long seed = world ^ (0xC17L * (zone + 1));
            CityPlan plan = CityPlanner.plan(hts, p, x, z, ex, ez, hts.ground(ex, ez), seed);
            String air = String.join(" | ", plan.log.stream().filter(l -> l.contains("airport") || l.contains("drained")).toList());
            System.out.println("  try " + tries + ": zone " + zone + " " + x + "," + z + " (" + (int) Math.hypot(x - px, z - pz) + " from the player" + (pick[7] == 1 ? ", ground to be made" : "") + ") -> " + plan.houses.size() + " houses; " + air);
            if (plan.airport == null || plan.size() == 0 || plan.houses.size() < 50 && tries < 6) {   // CampaignCities.CAPITAL_MIN_HOUSES
                System.out.println("  given up: " + String.join("; ", plan.log.stream().filter(l -> l.contains("main street") || l.contains("airport")).toList()));
                failed = Arrays.copyOf(failed, failed.length + 2);
                failed[failed.length - 2] = x;
                failed[failed.length - 1] = z;
                continue;
            }
            CityChecks.Scene here = new CityChecks.Scene(kind, x, z, Math.atan2(pick[5], pick[4]), hts::ground, null);
            here.waterF = hts::water;
            int before = CityChecks.failed;
            CityAirportChecks.gates(here, p, plan);
            CityTerraformBench.check(CityChecks.failed == before, kind + ": the airport gates of the city checks");
            String banks = CityTerraformBench.summary(plan);
            String stage = pick[7] == 1 ? (pick[6] == 1 ? "made near" : "made in a zone") : pick[6] == 1 ? "near" : "zone";
            String tier = air.contains("ground made") ? "made" : air.contains("levelled harder") ? "harder" : "as it lies";
            if (air.contains("drained")) tier += ", drained";
            if (blocks != null) CityTerraformBench.dump(here, plan, new File(blocks, kind + "-airport.txt.gz"));
            return "| " + kind + " | " + px + "," + pz + " | " + tries + " | " + stage + " | " + x + "," + z + " (" + (int) Math.hypot(x - px, z - pz) + ") | level " + (plan.airport.floor - 1) + ", " + tier
                    + " | " + banks + " | " + plan.airportBanks.size() + " | " + plan.houses.size() + " | " + String.format("%.1f", search) + " |";
        }
        CityTerraformBench.check(false, kind + ": a capital with its airport within six tries");
        return "| " + kind + " | " + px + "," + pz + " | 6 | failed | - | - | - | - | - | " + String.format("%.1f", search) + " |";
    }
}
