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

    /**
     * The chat a player would read, as CampaignCities and CampaignCityBuild word it (their messages copied here, the numbers the
     * simulation's own), printed as "CHAT " lines: what the command looks like from the player's side.
     */
    static void chat(String line) {
        System.out.println("CHAT " + line);
    }

    static final String[] STAGE = {"", "看你周围的地面", "在你周围试机场位置", "看各区的地面", "在各区试机场位置",
            "没有现成的地方，准备在你周围改地形", "准备在各区改地形", "在你周围算改地形的土方", "在各区算改地形的土方"};

    static String run(String kind, int px, int pz, Gen t, double[][] zx, double[][] zz, long world, ExecutorService pool, File blocks) throws Exception {
        CityParams p = new CityParams();
        p.radius = CityParams.CAPITAL_RADIUS;
        p.capital = true;
        List<List<double[]>> avoid = new ArrayList<>();
        for (int k = 0; k < 4; k++) avoid.add(List.of(new double[]{0, 0, 3000}));   // the spawn (taken at the origin)
        int[] failed = new int[0];
        double search = 0;
        chat("> /campaign cities capital");
        chat("正在找放得下首都和机场的地方：先找你周围 " + CitySiting.CAPITAL_SEARCH + " 格，没有就找四个区（后台算，一般一两分钟，难找的地方更久，每半分钟报一次进度），找到后在聊天栏告诉你，可点击传送过去");
        for (int tries = 1; tries <= 6; tries++) {
            CitySiting.CapitalSearch prog = new CitySiting.CapitalSearch();
            long t0 = System.nanoTime();
            ScheduledExecutorService tick = Executors.newSingleThreadScheduledExecutor(job -> { Thread th = new Thread(job); th.setDaemon(true); return th; });
            tick.scheduleAtFixedRate(() -> {
                System.out.printf("    searching %.0f s: stage %d, %d/%d, %d heights read%n", (System.nanoTime() - t0) / 1e9, prog.stage, prog.done.get(), prog.total, t.memo.size());
                chat("[首都] 正在找首都选址：" + STAGE[Math.max(1, Math.min(8, prog.stage))] + " " + prog.done.get() + "/" + prog.total + "（已 " + Math.round((System.nanoTime() - t0) / 1e9) + " 秒）");
            }, 30, 30, TimeUnit.SECONDS);
            int[] pick = CitySiting.capitalSite(t, p, px, pz, Math.PI, zx, zz, new boolean[]{true, true, true, true}, avoid, -1, failed, prog);
            tick.shutdownNow();
            search += (System.nanoTime() - t0) / 1e9;
            CityTerraformBench.check(pick != null, kind + ": the search finds a place for the capital (try " + tries + ", stage " + prog.stage + ")");
            if (pick == null) return "| " + kind + " | " + px + "," + pz + " | " + tries + " | none | - | - | - | - | - | " + String.format("%.1f", search) + " |";
            int x = pick[0], z = pick[1], zone = pick[3], ex = x + pick[4], ez = z + pick[5];
            p.province = zone;
            chat("[首都] 首都选在区 " + zone + " 的 " + x + "," + z + "（离你 " + (int) Math.hypot(x - px, z - pz) + " 格" + (pick[6] == 1 ? "" : "，你周围放不下")
                    + (pick[7] == 1 ? "；附近没有现成的平地，会改地形给机场平出一块场地，土方约 " + (pick[8] >= 10000 ? pick[8] / 10000 + " 万" : pick[8] + " ") + "方块，四周修成能走的坡" : "，机场放得下")
                    + "），半径 " + CityParams.CAPITAL_RADIUS + "。人到中心 " + (CityParams.CAPITAL_RADIUS + 160) + " 格内就开始准备，/campaign cities status 看进度 [点这里传送到中心]");
            int x0 = x - CityHeights.span(p.radius) / 2;
            chat("[首都] 开始准备：分 " + ((((x0 + CityHeights.span(p.radius) - 1) >> 4) - (x0 >> 4)) / 8 + 1) + " 片借区块、读地形（要几分钟，人别走远），然后规划约十几秒");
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
                String log = String.join("; ", plan.log);
                String why = log.contains("no main street") ? "主街铺不出去（中心或进城方向上是水或太陡）" : plan.airport == null ? "机场放不下（连改地形也放不下）"
                        : plan.size() > 0 && plan.houses.size() < 50 ? "城太小（只有 " + plan.houses.size() + " 栋房子，地太陡或水太多）" : "规划结果为空";
                chat("[首都] 首都在 " + x + "," + z + " 没建成：" + why + "。换个地方再试（第 " + (tries + 1) + "/6 次）");
                failed = Arrays.copyOf(failed, failed.length + 2);
                failed[failed.length - 2] = x;
                failed[failed.length - 1] = z;
                continue;
            }
            {
                long fill = 0, cut = 0;
                for (int[] r : plan.airportBanks.values()) { if (r[1] == CityEarthworks.CUT) cut += r[2] - r[0]; else fill += Math.max(0, r[0] - r[2]); }
                boolean made = plan.log.stream().anyMatch(l -> l.contains("ground made for it")), drained = plan.log.stream().anyMatch(l -> l.contains("ground drained"));
                int ad = (int) Math.hypot(plan.airport.x((int) CityAirport.AC, 60) - x, plan.airport.z((int) CityAirport.AC, 60) - z);
                chat("[首都] 规划完成：" + plan.name + "，" + plan.houses.size() + " 栋房子" + plan.squareWords() + "，机场在中心以外 " + ad + " 格" + (made ? "，机场场地是改地形造出来的" : "") + (drained ? "，城里的浅水塘填平了" : "")
                        + (fill + cut > 0 ? "，场地四周修坡（填 " + fill + "、挖 " + cut + " 方块）" : "") + "，共 " + plan.size() + " 个方块。开始施工：离你近的区块先盖，人要在附近");
            }
            CityChecks.Scene here = new CityChecks.Scene(kind, x, z, Math.atan2(pick[5], pick[4]), hts::ground, null);
            here.waterF = hts::water;
            here = CityChecks.graded(here, plan);                  // CITY-26: the ground the town stands on
            int before = CityChecks.failed;
            CityAirportChecks.gates(here, p, plan);
            CitySquareChecks.gates(here, p, plan);                   // CITY-24
            CityFlakChecks.gates(here, p, plan);                     // CITY-25
            CityTerrainChecks.gates(here, hts, p, plan);           // CITY-26: no cliffs, the shores walled, no plants left in the air
            if (System.getProperty("sim.grid") != null) {           // debugging: tops (s: street level, l: lot, else the ground's top) over x0,z0,x1,z1
                String[] gb = System.getProperty("sim.grid").split(",");
                for (int qz = Integer.parseInt(gb[1]); qz <= Integer.parseInt(gb[3]); qz++) {
                    StringBuilder b = new StringBuilder("  grid z " + qz + ":");
                    for (int qx = Integer.parseInt(gb[0]); qx <= Integer.parseInt(gb[2]); qx++) {
                        long c = CityPlan.cell(qx, qz);
                        b.append(String.format(" %4s", plan.street.containsKey(c) ? "s" + plan.street.get(c) : plan.lots.contains(c) ? "L" : String.valueOf(CityTerrainChecks.top(here, plan, qx, qz))));
                    }
                    System.out.println(b);
                }
            }
            if (System.getProperty("sim.grid") != null)
                for (int[] f : plan.flak) System.out.println("  flak " + (f[0] == 0 ? "heavy" : "light") + " at " + f[1] + "," + f[2] + " level " + f[3]);
            if (System.getProperty("sim.col") != null)              // debugging: plan columns at x,z;x,z...
                for (String xz : System.getProperty("sim.col").split(";")) {
                    int qx = Integer.parseInt(xz.split(",")[0]), qz = Integer.parseInt(xz.split(",")[1]);
                    long c = CityPlan.cell(qx, qz);
                    StringBuilder b = new StringBuilder("  col " + xz + " ground " + here.ground(qx, qz) + " street " + plan.street.get(c) + " kind " + plan.streetKind.get(c) + (plan.lots.contains(c) ? " lot" : "") + (plan.monument.contains(c) ? " monument" : "") + ":");
                    for (int y = here.ground(qx, qz) - 24; y <= here.ground(qx, qz) + 12; y++) { String bb = plan.get(qx, y, qz); if (bb != null) b.append(" ").append(y).append("=").append(bb.replace("minecraft:", "").replaceAll("\\[.*", "")); }
                    System.out.println(b);
                }
            CityTerraformBench.check(CityChecks.failed == before, kind + ": the airport gates of the city checks");
            String banks = CityTerraformBench.summary(plan);
            String stage = pick[7] == 1 ? (pick[6] == 1 ? "made near" : "made in a zone") : pick[6] == 1 ? "near" : "zone";
            String tier = air.contains("ground made") ? "made" : air.contains("levelled harder") ? "harder" : "as it lies";
            if (air.contains("drained")) tier += ", drained";
            if (blocks != null) CityTerraformBench.dump(here, plan, new File(blocks, kind + "-airport.txt.gz"));
            if (blocks != null && plan.squareRadius > 0) CityTerraformBench.square(here, plan, plan.squareRadius + 40, new File(blocks, kind + "-square.txt.gz"));   // CITY-24
            return "| " + kind + " | " + px + "," + pz + " | " + tries + " | " + stage + " | " + x + "," + z + " (" + (int) Math.hypot(x - px, z - pz) + ") | level " + (plan.airport.floor - 1) + ", " + tier
                    + " | " + banks + " | " + plan.airportBanks.size() + " | " + plan.houses.size() + " | " + String.format("%.1f", search) + " |";
        }
        CityTerraformBench.check(false, kind + ": a capital with its airport within six tries");
        return "| " + kind + " | " + px + "," + pz + " | 6 | failed | - | - | - | - | - | " + String.format("%.1f", search) + " |";
    }
}
