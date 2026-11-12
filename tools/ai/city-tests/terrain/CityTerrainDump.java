import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.GZIPOutputStream;

/**
 * CITY-8 (user 11-03 "mc里面地形没有你想的那么理想 河流会更弯曲 山地也会更多"): real 1.20.1 overworld terrain for the city checks.
 * Finds city sites of a few kinds with the vanilla multi-noise biomes (river through or beside the town, coast, hills, river in
 * hills), then samples each site's square column by column from the vanilla noise generator: ground = OCEAN_FLOOR_WG height - 1,
 * water surface = WORLD_SURFACE_WG height - 1 where it is above the ground. Writes one gzip file per site:
 * "CTD1", int x0, z0, size, sea, then size*size shorts ground, size*size shorts water (-32768 = none), row x-major (as CityHeights).
 * Usage: java CityTerrainDump <seed> <outDir> <size> [ranks] [kinds]: ranks (default 1) the best sites per kind to dump (the
 * second and on as mc-kind-1, mc-kind-2: the next sites the game would try after rejecting one), kinds a comma list to keep
 * (user 11-12: also badlands, desert, snowy, savanna, swamp, windswept, jungle, cherry: by the biome at the centre).
 */
public class CityTerrainDump {
    static NoiseBasedChunkGenerator gen;
    static RandomState rs;
    static LevelHeightAccessor h = LevelHeightAccessor.create(-64, 384);
    static BiomeSource biomes;

    static String biome(int x, int z) {
        Holder<Biome> b = biomes.getNoiseBiome(x >> 2, 64 >> 2, z >> 2, rs.sampler());
        return b.unwrapKey().map(k -> k.location().getPath()).orElse("?");
    }

    /** User 11-12: a site kind by the biome at the centre (asked for by name in the kinds list), or null. */
    static String biomeKind(String b) {
        if (b.contains("badlands")) return "badlands";
        if (b.equals("desert")) return "desert";
        if (b.equals("snowy_plains") || b.equals("snowy_taiga") || b.equals("ice_spikes")) return "snowy";
        if (b.equals("savanna_plateau") || b.equals("windswept_savanna")) return "savanna";
        if (b.contains("swamp")) return "swamp";
        if (b.startsWith("windswept")) return "windswept";
        if (b.contains("jungle")) return "jungle";
        if (b.equals("cherry_grove")) return "cherry";
        return null;
    }

    static int ground(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs) - 1; }
    static int surface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, h, rs) - 1; }

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider p = VanillaRegistries.createLookup();
        Holder<NoiseGeneratorSettings> settings = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var noises = p.lookupOrThrow(Registries.NOISE);
        biomes = MultiNoiseBiomeSource.createFromPreset(p.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        long seed = Long.parseLong(a[0]);
        File out = new File(a[1]);
        int size = Integer.parseInt(a[2]), half = size / 2, ranks = a.length > 3 ? Integer.parseInt(a[3]) : 1;
        Set<String> keep = a.length > 4 ? new HashSet<>(Arrays.asList(a[4].split(","))) : null;
        out.mkdirs();
        gen = new NoiseBasedChunkGenerator(biomes, settings);
        rs = RandomState.create(settings.value(), noises, seed);
        int sea = 63;
        // 1. candidates every 192 blocks: biome at the centre and on rings of 24, 48 and 72
        Map<String, List<int[]>> found = new TreeMap<>();
        for (int x = -6144; x <= 6144; x += 192)
            for (int z = -6144; z <= 6144; z += 192) {
                String c = biome(x, z);
                if (c.contains("ocean") || c.contains("river") || c.equals("beach") || c.contains("peaks") || c.contains("slopes")) continue;
                String byBiome = biomeKind(c);                // user 11-12: towns on every kind of ground, by the biome at the centre
                if (byBiome != null && keep != null && keep.contains(byBiome)) { found.computeIfAbsent(byBiome, k -> new ArrayList<>()).add(new int[]{x, z}); continue; }
                if (c.contains("swamp")) continue;
                int river = 0, river48 = 0, ocean = 0, beach = 0, hills = 0, ringN = 0;
                for (int r : new int[]{24, 48, 72})
                    for (int k = 0; k < 16; k++) {
                        double t = k * Math.PI / 8;
                        String b = biome((int) Math.round(x + Math.cos(t) * r), (int) Math.round(z + Math.sin(t) * r));
                        ringN++;
                        if (b.contains("river")) { river++; if (r <= 48) river48++; }
                        if (b.contains("ocean")) ocean++;
                        if (b.equals("beach") || b.equals("stony_shore")) beach++;
                        if (b.contains("windswept") || b.contains("meadow") || b.contains("grove") || b.contains("plateau") || b.contains("taiga") && !b.contains("snowy")) hills++;
                    }
                String kind = null;
                if (river48 >= 3 && river <= 12 && ocean == 0) kind = hills >= 10 ? "river-hills" : "river";
                else if (ocean >= 6 && ocean <= 20 && (beach > 0 || ocean > 0)) kind = "coast";
                else if (hills >= 30 && river == 0 && ocean == 0) kind = "hills";
                if (kind != null) found.computeIfAbsent(kind, k -> new ArrayList<>()).add(new int[]{x, z});
            }
        for (Map.Entry<String, List<int[]>> e : found.entrySet()) System.out.println(e.getKey() + ": " + e.getValue().size() + " candidates");
        // 2. per kind, the candidate the game's siting would like most (centre dry, flattest 5x5), among the first 40
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors()));
        for (Map.Entry<String, List<int[]>> e : found.entrySet()) {
            if (keep != null && !keep.contains(e.getKey())) continue;
            List<double[]> ranked = new ArrayList<>();
            List<int[]> list = e.getValue();
            Collections.shuffle(list, new Random(seed));
            for (int[] c : list.subList(0, Math.min(40, list.size()))) {
                if (surface(c[0], c[1]) > ground(c[0], c[1])) continue;
                double sum = 0, sq = 0;
                int n = 0, wet = 0;
                for (int i = -2; i <= 2; i++)
                    for (int j = -2; j <= 2; j++) {
                        int sx = c[0] + i * 36, sz = c[1] + j * 36, g = ground(sx, sz);
                        if (surface(sx, sz) > g || g < sea) { wet++; continue; }
                        sum += g; sq += (double) g * g; n++;
                    }
                if (n < 12) continue;
                double mean = sum / n, sd = Math.sqrt(Math.max(0, sq / n - mean * mean));
                // hills: the most relief a town is still sited on; the others: the flattest
                String kd = e.getKey();
                double cost = kd.startsWith("hills") || kd.endsWith("hills") || kd.equals("windswept") || kd.equals("badlands") || kd.equals("cherry") ? Math.abs(sd - 9) : sd + wet * 0.3;
                ranked.add(new double[]{cost, c[0], c[1]});
            }
            ranked.sort(Comparator.comparingDouble(r -> r[0]));
            for (int rank = 0; rank < Math.min(ranks, ranked.size()); rank++) {
            double bestSd = ranked.get(rank)[0];
            final int cx = (int) ranked.get(rank)[1], cz = (int) ranked.get(rank)[2];
            short[] g = new short[size * size], w = new short[size * size];
            List<Future<?>> fs = new ArrayList<>();
            for (int i0 = 0; i0 < size; i0++) {
                final int i = i0;
                fs.add(pool.submit(() -> {
                    for (int j = 0; j < size; j++) {
                        int x = cx - half + i, z = cz - half + j;
                        int gr = ground(x, z), su = surface(x, z);
                        g[i * size + j] = (short) gr;
                        w[i * size + j] = su > gr ? (short) su : Short.MIN_VALUE;
                    }
                }));
            }
            for (Future<?> f : fs) f.get();
            File f = new File(out, "mc-" + e.getKey() + (rank > 0 ? "-" + rank : "") + ".bin.gz");
            try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(f))))) {
                o.writeBytes("CTD1");
                o.writeInt(cx - half); o.writeInt(cz - half); o.writeInt(size); o.writeInt(sea);
                for (short s : g) o.writeShort(s);
                for (short s : w) o.writeShort(s);
            }
            int wetN = 0, min = 999, max = -999;
            for (int k = 0; k < g.length; k++) { if (w[k] != Short.MIN_VALUE || g[k] < sea) wetN++; else { min = Math.min(min, g[k]); max = Math.max(max, g[k]); } }
            System.out.printf("%s: site %d,%d (seed %d, siting sd cost %.1f) -> %s  wet %d%%, dry ground %d..%d%n", e.getKey(), cx, cz, seed, bestSd, f.getName(), wetN * 100 / g.length, min, max);
            }
        }
        pool.shutdown();
    }
}
