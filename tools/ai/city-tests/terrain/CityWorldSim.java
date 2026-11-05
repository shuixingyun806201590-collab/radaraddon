import com.yourname.radaraddon.campaign.city.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;

/**
 * A campaign world for a seed, the game's way, offline: the four zones as CampaignRuntime.initialize draws them (12-gons round
 * (+-10000, +-10000), radius 6200-7800 from Random(seed ^ 0x43414d504149474e)), each zone's city sited as CampaignCities does
 * (CitySiting.candidates on a 192 grid, CitySiting.score on the vanilla 1.20.1 generator heights, the lowest score; its radius by
 * CitySiting.radius; its seed world ^ 0xC17 * (zone + 1)), the site's ground sampled as the game's snapshot (CityHeights.span),
 * planned (province = zone) and, if the plan comes out empty, the site given up for the next (RD-5). Campaign nodes and ruins are
 * not known offline (they are avoided in the game); the road's end is taken as the first dry point on the rim.
 * Writes each zone's site as zone<N>.bin.gz (CityTerrainDump's format) into the out dir for CitySimulate and mc-render.
 * Usage: java CityWorldSim <seed> <outDir>   (classpath: mapped.jar, its libraries, the compiled city classes and city-tests)
 */
public class CityWorldSim {
    static NoiseBasedChunkGenerator gen;
    static RandomState rs;
    static LevelHeightAccessor h = LevelHeightAccessor.create(-64, 384);

    static int ground(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs) - 1; }
    static int surface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, h, rs) - 1; }

    /** The generator's heights as the game's siting reads them (memoised: the 33 samples of neighbouring candidates overlap little, the radius' 37 too). */
    static final class Gen implements CityTerrain {
        final Map<Long, int[]> memo = new ConcurrentHashMap<>();
        int[] at(int x, int z) { return memo.computeIfAbsent(CityPlan.cell(x, z), k -> { int g = CityWorldSim.ground(x, z), s = CityWorldSim.surface(x, z); return new int[]{g, s > g ? s : Integer.MIN_VALUE}; }); }
        public int ground(int x, int z) { return at(x, z)[0]; }
        public int water(int x, int z) { return at(x, z)[1]; }
        public int seaLevel() { return 63; }
    }

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider p = VanillaRegistries.createLookup();
        Holder<NoiseGeneratorSettings> settings = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var noises = p.lookupOrThrow(Registries.NOISE);
        BiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(p.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        long world = Long.parseLong(a[0]);
        File out = new File(a[1]);
        out.mkdirs();
        gen = new NoiseBasedChunkGenerator(biomes, settings);
        rs = RandomState.create(settings.value(), noises, world);
        Gen t = new Gen();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors()), job -> { Thread th = new Thread(job); th.setDaemon(true); return th; });
        Random r = new Random(world ^ 0x43414d504149474eL);
        int base = new CityParams().radius;
        for (int zone = 0; zone < 4; zone++) {
            double[] px = new double[12], pz = new double[12];
            double zx = (zone % 2 == 0 ? -1 : 1) * 10000, zz = (zone < 2 ? -1 : 1) * 10000;
            for (int i = 0; i < 12; i++) { double ang = i * Math.PI / 6, rad = 6200 + r.nextDouble() * 1600; px[i] = zx + Math.cos(ang) * rad; pz[i] = zz + Math.sin(ang) * rad; }
            long seed = world ^ (0xC17L * (zone + 1));
            List<double[]> avoid = new ArrayList<>();
            avoid.add(new double[]{0, 0, 3000});                                  // the world spawn (taken at the origin)
            List<int[]> cands = CitySiting.candidates(px, pz, avoid, (int) Math.ceil(base * CitySiting.MAX_GROWTH), 192, seed, false);
            // score them all at once (the game: one every 10 ticks), best first
            List<double[]> scored = new ArrayList<>();
            List<Future<double[]>> fs = new ArrayList<>();
            for (int[] c : cands) fs.add(pool.submit(() -> new double[]{CitySiting.score(t, c[0], c[1], base), c[0], c[1]}));
            for (Future<double[]> f : fs) { double[] s = f.get(); if (!Double.isNaN(s[0])) scored.add(s); }
            scored.sort(Comparator.comparingDouble(s -> s[0]));
            System.out.printf("zone %d: %d candidates, %d usable%n", zone, cands.size(), scored.size());
            List<double[]> rejected = new ArrayList<>();
            for (double[] best : scored) {
                int x = (int) best[1], z = (int) best[2];
                boolean near = false;
                for (double[] rj : rejected) if (Math.hypot(rj[0] - x, rj[1] - z) < base * 2.0 + Math.ceil(base * CitySiting.MAX_GROWTH)) near = true;
                if (near) continue;                                               // RD-5: round a rejected site
                int radius = CitySiting.radius(t, x, z, base), size = CityHeights.span(radius), half = size / 2;
                short[] g = new short[size * size], w = new short[size * size];
                List<Future<?>> rows = new ArrayList<>();
                for (int i0 = 0; i0 < size; i0++) {
                    final int i = i0;
                    rows.add(pool.submit(() -> {
                        for (int j = 0; j < size; j++) {
                            int gx = x - half + i, gz = z - half + j, gg = ground(gx, gz), su = surface(gx, gz);
                            g[i * size + j] = (short) gg;
                            w[i * size + j] = su > gg ? (short) su : Short.MIN_VALUE;
                        }
                    }));
                }
                for (Future<?> f : rows) f.get();
                File f = new File(out, "zone" + zone + ".bin.gz");
                try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(f))))) {
                    o.writeBytes("CTD1");
                    o.writeInt(x - half); o.writeInt(z - half); o.writeInt(size); o.writeInt(63);
                    for (short s : g) o.writeShort(s);
                    for (short s : w) o.writeShort(s);
                }
                CityChecks.Scene sc = CitySimulate.load(f, "zone" + zone);
                CityParams cp = new CityParams();
                cp.radius = radius;
                cp.province = zone;
                CityPlan plan = CityPlanner.plan(sc, cp, sc.cx, sc.cz, sc.entry, seed);
                if (plan.houses.isEmpty()) {
                    System.out.printf("zone %d: site %d,%d (score %.1f) planned empty (%s): given up%n", zone, x, z, best[0], plan.log.get(plan.log.size() - 1));
                    rejected.add(new double[]{x, z});
                    continue;
                }
                System.out.printf("zone %d: site %d,%d (score %.1f, radius %d) -> %s%n", zone, x, z, best[0], radius, f.getName());
                break;
            }
        }
        pool.shutdown();
    }
}
