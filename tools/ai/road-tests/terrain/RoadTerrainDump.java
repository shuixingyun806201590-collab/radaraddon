import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.GZIPOutputStream;

/**
 * User 11-12 ("你看还能怎么跑吧 怎么升级 用各种各样地形去测试"): real 1.20.1 overworld ground for the road planner. Finds, in the
 * vanilla multi-noise biomes and the vanilla noise heights, two dry points joined across a kind of ground the planner must cross:
 * <ul>
 * <li>strait: one sea crossing 300-700 long; open-sea: deep ocean 900-1300 (RD-13: bridged, no ferry); archipelago: warm or
 * lukewarm sea with islands on the way; river: one river 200-400; swamp: swamp or mangrove swamp; frozen: frozen ocean or river;
 * cliff: one end at least 85 high by the sea; mountains: peaks and slopes, dry.</li>
 * </ul>
 * Then samples the square round both (the line's bounds and 192 more, at most 1600) every 2 blocks: ground = OCEAN_FLOOR_WG
 * height - 1, water surface = WORLD_SURFACE_WG height - 1 where it is over the ground. Writes rd-&lt;kind&gt;.bin.gz:
 * "RTD1", int x0, z0, size, step, sea; int nodes, then x, z of each in the square; UTF what was found; then (size/step)^2 shorts
 * ground and as many water (-32768 none), row x-major. RoadRealChecks reads them.
 * Usage: java RoadTerrainDump &lt;seed&gt; &lt;outDir&gt; [kinds, comma list]   (classpath: mapped.jar, its libraries)
 */
public class RoadTerrainDump {
    static NoiseBasedChunkGenerator gen;
    static RandomState rs;
    static BiomeSource biomes;
    static final LevelHeightAccessor H = LevelHeightAccessor.create(-64, 384);
    static final int SEA = 63, STEP = 2, MARGIN = 192, MAX = 1600;

    static String biome(int x, int z) {
        Holder<Biome> b = biomes.getNoiseBiome(x >> 2, 64 >> 2, z >> 2, rs.sampler());
        return b.unwrapKey().map(k -> k.location().getPath()).orElse("?");
    }

    static int ground(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, H, rs) - 1; }

    static int surface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, H, rs) - 1; }

    static boolean wetBiome(String b) {
        return b.contains("ocean") || b.contains("river") || b.equals("beach") || b.equals("snowy_beach") || b.equals("stony_shore");
    }

    static boolean dryEnd(int x, int z) {
        return surface(x, z) <= ground(x, z) && ground(x, z) >= SEA;
    }

    /** What lies along A-B, a biome every 32: [n, ocean, deep, warm, frozen, river, swamp, peaks, transitions land/water]. */
    static int[] along(int ax, int az, int bx, int bz) {
        int n = (int) Math.max(2, Math.hypot(bx - ax, bz - az) / 32);
        int[] c = new int[9];
        boolean last = false;
        for (int k = 0; k <= n; k++) {
            int x = ax + (bx - ax) * k / n, z = az + (bz - az) * k / n;
            String b = biome(x, z);
            boolean wet = b.contains("ocean") || b.contains("river");
            c[0]++;
            if (b.contains("ocean")) c[1]++;
            if (b.startsWith("deep")) c[2]++;
            if (b.startsWith("warm") || b.startsWith("lukewarm") || b.startsWith("deep_lukewarm")) c[3]++;
            if (b.contains("frozen")) c[4]++;
            if (b.contains("river")) c[5]++;
            if (b.contains("swamp")) c[6]++;
            if (b.contains("peaks") || b.contains("slopes")) c[7]++;
            if (k > 0 && wet != last) c[8]++;
            last = wet;
        }
        return c;
    }

    static boolean fits(String kind, int[] c, double d) {
        double n = c[0], ocean = c[1] / n, deep = c[2] / n, warm = c[3] / n, frozen = c[4] / n, river = c[5] / n, swamp = c[6] / n, peaks = c[7] / n;
        switch (kind) {
            case "strait": return d >= 300 && d <= 700 && ocean >= 0.4 && ocean <= 0.8 && deep == 0 && frozen == 0 && c[8] == 2;
            case "open-sea": return d >= 900 && d <= 1300 && deep >= 0.5 && ocean >= 0.85 && c[8] == 2;
            case "archipelago": return d >= 500 && d <= 1000 && warm >= 0.4 && c[8] >= 4;
            case "river": return d >= 200 && d <= 400 && river >= 0.05 && river <= 0.3 && ocean == 0 && c[8] == 2;
            case "swamp": return d >= 300 && d <= 600 && swamp >= 0.6 && ocean == 0;
            case "frozen": return d >= 300 && d <= 700 && frozen >= 0.3 && c[8] >= 2 && deep == 0;
            case "cliff": return d >= 300 && d <= 700 && ocean >= 0.3 && ocean <= 0.7 && deep == 0 && c[8] == 2;
            case "mountains": return d >= 600 && d <= 1000 && peaks >= 0.6 && ocean == 0 && river == 0;
            default: return false;
        }
    }

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider p = VanillaRegistries.createLookup();
        Holder<NoiseGeneratorSettings> settings = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        biomes = MultiNoiseBiomeSource.createFromPreset(p.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        long seed = Long.parseLong(a[0]);
        File out = new File(a[1]);
        out.mkdirs();
        List<String> kinds = a.length > 2 ? Arrays.asList(a[2].split(",")) : List.of("strait", "open-sea", "archipelago", "river", "swamp", "frozen", "cliff", "mountains");
        gen = new NoiseBasedChunkGenerator(biomes, settings);
        rs = RandomState.create(settings.value(), p.lookupOrThrow(Registries.NOISE), seed);
        // dry land points every 160 blocks over the campaign's four zones and between them
        List<int[]> land = new ArrayList<>();
        for (int x = -16000; x <= 16000; x += 160)
            for (int z = -16000; z <= 16000; z += 160) {
                String b = biome(x, z);
                if (!wetBiome(b)) land.add(new int[]{x, z});
            }
        Collections.shuffle(land, new Random(seed));
        System.out.println("land points " + land.size());
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1));
        for (String kind : kinds) {
            int[] best = null;
            String what = null;
            int looked = 0;
            Set<Long> tried = new HashSet<>();
            search:
            for (int[] s : land) {
                String bs = biome(s[0], s[1]);
                if (kind.equals("cliff") && !(bs.contains("windswept") || bs.contains("stony") || bs.contains("peaks") || bs.contains("slopes") || bs.contains("grove"))) continue;
                for (int dir = 0; dir < 16; dir++) {
                    double t = dir * Math.PI / 8;
                    for (int d = 200; d <= 1300; d += 100) {
                        int bx = (int) Math.round(s[0] + Math.cos(t) * d), bz = (int) Math.round(s[1] + Math.sin(t) * d);
                        if (wetBiome(biome(bx, bz))) continue;
                        int[] c = along(s[0], s[1], bx, bz);
                        if (!fits(kind, c, d)) continue;
                        if (!tried.add(((long) s[0] << 32) ^ (bx & 0xffffffffL))) continue;
                        if (++looked > 400) break search;
                        // the heights: both ends dry; the water along it as the kind needs
                        if (!dryEnd(s[0], s[1]) || !dryEnd(bx, bz)) continue;
                        int wet = 0, n = 0, high = Math.max(ground(s[0], s[1]), ground(bx, bz));
                        for (int k = 0; k <= d / 16; k++) {
                            int x = s[0] + (bx - s[0]) * k / (d / 16), z = s[1] + (bz - s[1]) * k / (d / 16);
                            n++;
                            if (surface(x, z) > ground(x, z)) wet++;
                        }
                        double wf = wet / (double) n;
                        boolean ok = switch (kind) {
                            case "mountains" -> wf == 0 && high >= 120;
                            case "cliff" -> wf >= 0.3 && high >= 85;
                            case "river" -> wf >= 0.04 && wf <= 0.35;
                            case "swamp" -> wf >= 0.05;
                            default -> wf >= 0.3;
                        };
                        if (!ok) continue;
                        best = new int[]{s[0], s[1], bx, bz};
                        what = kind + " " + s[0] + "," + s[1] + " (" + bs + ") to " + bx + "," + bz + " (" + biome(bx, bz) + "), " + d + " long, "
                                + Math.round(wf * 100) + "% water, ends " + ground(s[0], s[1]) + "/" + ground(bx, bz) + ", along " + Arrays.toString(c);
                        break search;
                    }
                }
            }
            if (best == null) { System.out.println(kind + ": none found (seed " + seed + ")"); continue; }
            int minX = Math.min(best[0], best[2]) - MARGIN, maxX = Math.max(best[0], best[2]) + MARGIN;
            int minZ = Math.min(best[1], best[3]) - MARGIN, maxZ = Math.max(best[1], best[3]) + MARGIN;
            int size = Math.min(MAX, ((Math.max(maxX - minX, maxZ - minZ) + 63) / 64) * 64);
            int x0 = (minX + maxX) / 2 - size / 2, z0 = (minZ + maxZ) / 2 - size / 2, n = size / STEP;
            short[] g = new short[n * n], w = new short[n * n];
            List<Future<?>> fs = new ArrayList<>();
            for (int i0 = 0; i0 < n; i0++) {
                final int i = i0;
                fs.add(pool.submit(() -> {
                    for (int j = 0; j < n; j++) {
                        int x = x0 + i * STEP, z = z0 + j * STEP, gr = ground(x, z), su = surface(x, z);
                        g[i * n + j] = (short) gr;
                        w[i * n + j] = su > gr ? (short) su : Short.MIN_VALUE;
                    }
                }));
            }
            for (Future<?> f : fs) f.get();
            File f = new File(out, "rd-" + kind + ".bin.gz");
            try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(f))))) {
                o.writeBytes("RTD1");
                o.writeInt(x0); o.writeInt(z0); o.writeInt(size); o.writeInt(STEP); o.writeInt(SEA);
                o.writeInt(2);
                o.writeInt(best[0] - x0); o.writeInt(best[1] - z0); o.writeInt(best[2] - x0); o.writeInt(best[3] - z0);
                o.writeUTF("seed " + seed + ": " + what);
                for (short v : g) o.writeShort(v);
                for (short v : w) o.writeShort(v);
            }
            System.out.println(f.getName() + " " + size + "x" + size + ": " + what);
        }
        pool.shutdown();
    }
}
