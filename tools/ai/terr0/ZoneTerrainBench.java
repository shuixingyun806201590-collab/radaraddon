import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TERR-0 offline bench (card 3.4 / 4): the real 1.20.1 generator on a size x size square around the test triangle.
 * Variants: V vanilla overworld; Z0 the sample router (15 x zone_blend) with no zone file; Z the sample router with the
 * zone; A vanilla amplified (reference). Ground = OCEAN_FLOOR_WG - 1 per column; biomes at quart resolution at ground level.
 * Writes PNGs (height, biome, diff) and prints the acceptance numbers.
 * Usage: java ZoneTerrainBench <seed> <outDir> [size=1600] [zone ax az bx bz cx cz]
 */
public class ZoneTerrainBench {
    static final LevelHeightAccessor H = LevelHeightAccessor.create(-64, 384);
    static HolderLookup.Provider P;
    static int size, x0, z0;
    static ZoneTerrainShape zone;
    static double BAND = 128;
    static final boolean TERR1 = "terr1".equals(System.getProperty("terr0.mode"));

    record Gen(String name, NoiseBasedChunkGenerator gen, RandomState rs, BiomeSource biomes, boolean zoned) {}

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        P = VanillaRegistries.createLookup();
        long seed = Long.parseLong(a[0]);
        File out = new File(a[1]); out.mkdirs();
        size = a.length > 2 ? Integer.parseInt(a[2]) : 1600;
        double[] c = a.length > 8 ? new double[]{Double.parseDouble(a[3]), Double.parseDouble(a[4]), Double.parseDouble(a[5]), Double.parseDouble(a[6]), Double.parseDouble(a[7]), Double.parseDouble(a[8])}
                : new double[]{512, -88, 512, 512, -88, 512};   // legs 600, hypotenuse midpoint ~300 from (0,0)
        int cx, cz;
        if (TERR1) {   // TERR-1: the seed's super-continent; window straddles the edge nearest the origin
            zone = ZoneTerrainLayout.forSeed(seed);
            double best = 1e18, bx = 0, bz = 0;
            for (int i = 0; i < zone.size(); i++) { double d = Math.hypot(zone.x(i), zone.z(i)); if (d < best) { best = d; } }
            double ang = Math.atan2(zone.z(0) + zone.z(6), zone.x(0) + zone.x(6));   // roughly towards the centre
            double r = Double.parseDouble(System.getProperty("terr0.at", "5300"));
            cx = (int) (Math.cos(ang) * r); cz = (int) (Math.sin(ang) * r);
        } else {
            zone = new ZoneTerrainShape(c[0], c[1], c[2], c[3], c[4], c[5]);
            cx = (int) Math.round((c[0] + c[2] + c[4]) / 3); cz = (int) Math.round((c[1] + c[3] + c[5]) / 3);
        }
        BAND = Double.parseDouble(System.getProperty("terr0.band", "128"));
        x0 = (cx - size / 2) & ~15; z0 = (cz - size / 2) & ~15;
        System.out.println("TERR0 bench seed " + seed + " area x " + x0 + ".." + (x0 + size - 1) + " z " + z0 + ".." + (z0 + size - 1) + " " + zone);
        var ns = P.lookupOrThrow(Registries.NOISE_SETTINGS);
        NoiseGeneratorSettings ow = ns.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value(), amp = ns.getOrThrow(NoiseGeneratorSettings.AMPLIFIED).value();
        NoiseRouter r = ow.noiseRouter(), q = amp.noiseRouter();
        NoiseRouter blended0 = new NoiseRouter(b(r.barrierNoise(), q.barrierNoise()), b(r.fluidLevelFloodednessNoise(), q.fluidLevelFloodednessNoise()),
                b(r.fluidLevelSpreadNoise(), q.fluidLevelSpreadNoise()), b(r.lavaNoise(), q.lavaNoise()), b(r.temperature(), q.temperature()),
                b(r.vegetation(), q.vegetation()), b(r.continents(), q.continents()), b(r.erosion(), q.erosion()), b(r.depth(), q.depth()),
                b(r.ridges(), q.ridges()), b(r.initialDensityWithoutJaggedness(), q.initialDensityWithoutJaggedness()), b(r.finalDensity(), q.finalDensity()),
                b(r.veinToggle(), q.veinToggle()), b(r.veinRidged(), q.veinRidged()), b(r.veinGap(), q.veinGap()));
        NoiseRouter blended = blended0;
        if ("spline".equals(System.getProperty("terr0.mode"))) {
            // variant B: keep the overworld router, blend only the three terrain-shaping splines it references
            var df = P.lookupOrThrow(Registries.DENSITY_FUNCTION);
            Map<DensityFunction, DensityFunction> swap = new HashMap<>();
            for (String k : new String[]{"offset", "factor", "jaggedness"}) {
                DensityFunction o = df.getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.DENSITY_FUNCTION, new net.minecraft.resources.ResourceLocation("overworld/" + k))).value();
                DensityFunction i = df.getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.DENSITY_FUNCTION, new net.minecraft.resources.ResourceLocation("overworld_amplified/" + k))).value();
                swap.put(o.mapAll(f -> f), new ZoneBlendFunction(o, i, 192, 64, Double.NaN));
            }
            blended = r.mapAll(f -> f instanceof DensityFunctions.HolderHolder hh && swap.containsKey(hh.function().value())
                    ? new DensityFunctions.HolderHolder(Holder.direct(swap.get(hh.function().value()))) : f);
            System.out.println("variant B (spline blend): swapped " + swap.size());
        }
        if (TERR1) {
            var df = P.lookupOrThrow(Registries.DENSITY_FUNCTION);
            java.util.function.Function<String, DensityFunction> get = k -> df.getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.DENSITY_FUNCTION, new net.minecraft.resources.ResourceLocation(k))).value();
            DensityFunction cont = get.apply("overworld/continents");
            DensityFunction lifted = DensityFunctions.add(DensityFunctions.constant(0.25), DensityFunctions.mul(DensityFunctions.constant(0.5), cont)).clamp(0.03, 1.0);
            DensityFunction contMatch = cont.mapAll(f -> f), contBlend = new ZoneBlendFunction(cont, lifted, 192, 64, -0.7);
            // match the value itself: spline coordinates hold it through a bare holder, not a HolderHolder
            DensityFunction.Visitor v1 = f -> f.equals(contMatch) ? contBlend : f;
            Map<DensityFunction, DensityFunction> swap = new HashMap<>();
            for (String k : new String[]{"offset", "factor", "jaggedness"})
                swap.put(get.apply("overworld/" + k).mapAll(v1), new ZoneBlendFunction(get.apply("overworld/" + k).mapAll(v1), get.apply("overworld_amplified/" + k).mapAll(v1), 192, 64, Double.NaN));
            DensityFunction.Visitor v2 = f -> { f = v1.apply(f); DensityFunction g = swap.get(f); return g != null ? g : f; };
            blended = r.mapAll(v2);
            System.out.println("TERR-1 router: continents lifted + 3 splines amplified; " + zone);
        }
        NoiseGeneratorSettings zs = new NoiseGeneratorSettings(ow.noiseSettings(), ow.defaultBlock(), ow.defaultFluid(), blended, ow.surfaceRule(),
                ow.spawnTarget(), ow.seaLevel(), ow.disableMobGeneration(), ow.aquifersEnabled(), ow.oreVeinsEnabled(), ow.useLegacyRandomSource());
        Gen V = gen("V", ow, seed, false), A = gen("A", amp, seed, false), Z0 = gen("Z0", zs, seed, false), Z = gen("Z", zs, seed, true);
        int step = 1;
        if (Boolean.getBoolean("terr0.timingOnly")) {   // quick cost check: every 2nd chunk, three rounds, outside chunks only
            for (int round = 0; round < 3; round++) {
                for (Gen g : new Gen[]{V, Z0, Z}) heights(g, 2);
                double[] v = CHUNK_MS.get("V"), q0 = CHUNK_MS.get("Z0"), qz = CHUNK_MS.get("Z"); double sv = 0, s0 = 0, sz = 0; int n = size / 16, cnt = 0;
                for (int ci = 0; ci < n; ci += 2) for (int ck = 0; ck < n; ck += 2) if (zone.columnDepth(x0 + ci * 16 + 8, z0 + ck * 16 + 8) < (TERR1 ? -320 : -64)) { cnt++; sv += v[ci * n + ck]; s0 += q0[ci * n + ck]; sz += qz[ci * n + ck]; }
                System.out.printf("TIMING-ONLY round %d outside %d chunks: vanilla %.2f, no-zone %.2f (x%.2f), zone %.2f (x%.2f)%n", round, cnt, sv / cnt, s0 / cnt, s0 / sv, sz / cnt, sz / sv);
            }
            return;
        }
        short[] hV = heights(V, step), hA = heights(A, step), hZ = heights(Z, step), hZ0 = heights(Z0, 4);  // every 4th chunk
        String[] bV = biomes(V, hV), bA = biomes(A, hA), bZ = biomes(Z, hZ), bZ0 = biomes(Z0, null);
        // 1. no zone file: identical to vanilla (every 4th column, biomes at every quart)
        long d0 = 0, n0 = 0;
        for (int i = 0; i < size; i++) for (int k = 0; k < size; k++) { if ((i >> 4) % 4 != 0 || (k >> 4) % 4 != 0) continue; n0++; if (hZ0[i * size + k] != hV[i * size + k]) d0++; }
        long bd0 = 0; int qn = size / 4;
        String[] bV64 = biomes(V, null);
        for (int i = 0; i < qn * qn; i++) if (!bZ0[i].equals(bV64[i])) bd0++;
        System.out.println("CHECK no-zone vs vanilla: heights differ " + d0 + "/" + n0 + ", biomes (y=64) differ " + bd0 + "/" + (qn * qn));
        // 2. outside the triangle = vanilla, deep inside (t = 1) = amplified
        long outN = 0, outD = 0, inN = 0, inD = 0, bandN = 0;
        int worst = 0, worstX = 0, worstZ = 0; long over8 = 0, over4 = 0; int[] hist = new int[20];
        for (int i = 0; i < size; i++) for (int k = 0; k < size; k++) {
            int x = x0 + i, z = z0 + k, idx = i * size + k;
            double t = tw(x, z, BAND);
            if (t == 0) { outN++; if (hZ[idx] != hV[idx]) outD++; }
            else if (t == 1) { inN++; if (hZ[idx] != hA[idx]) inD++; }
            else bandN++;
            // 3. band: extra step from blending between this column and its +x / +z neighbours
            if (i + 1 < size && k + 1 < size && (t > 0 || tw(x + 1, z, BAND) > 0 || tw(x, z + 1, BAND) > 0) && (t < 1 || tw(x + 1, z, BAND) < 1 || tw(x, z + 1, BAND) < 1)) {
                for (int dir = 0; dir < 2; dir++) {
                    int j = dir == 0 ? (i + 1) * size + k : i * size + k + 1;
                    int dz = Math.abs(hZ[j] - hZ[idx]), nat = Math.max(Math.abs(hV[j] - hV[idx]), Math.abs(hA[j] - hA[idx]));
                    int extra = Math.max(0, dz - nat);
                    hist[Math.min(19, extra)]++;
                    if (extra > 8) over8++;
                    if (extra > 4) over4++;
                    if (extra > worst) { worst = extra; worstX = x; worstZ = z; }
                }
            }
        }
        // natural statistics: share of steep pairs (>8) inside the band for each terrain on its own
        long[] st = new long[3]; long pairs = 0;
        for (int i = 0; i + 1 < size; i++) for (int k = 0; k + 1 < size; k++) {
            double t = tw(x0 + i, z0 + k, BAND); if (t <= 0 || t >= 1) continue;
            for (int dir = 0; dir < 2; dir++) { int idx = i * size + k, j = dir == 0 ? idx + size : idx + 1; pairs++;
                if (Math.abs(hV[j] - hV[idx]) > 8) st[0]++; if (Math.abs(hA[j] - hA[idx]) > 8) st[1]++; if (Math.abs(hZ[j] - hZ[idx]) > 8) st[2]++; }
        }
        System.out.printf("CHECK band steep pairs (>8) share: vanilla %.3f%%, amplified %.3f%%, zone %.3f%% of %d%n", st[0] * 100.0 / pairs, st[1] * 100.0 / pairs, st[2] * 100.0 / pairs, pairs);
        System.out.println("CHECK outside triangle == vanilla: differ " + outD + "/" + outN);
        System.out.println("CHECK deep inside (t=1) == amplified: differ " + inD + "/" + inN + "; band columns " + bandN);
        System.out.println("CHECK band extra step (beyond the larger natural step of vanilla/amplified): max " + worst + " at " + worstX + "," + worstZ + ", pairs >4: " + over4 + ", >8: " + over8 + ", histogram 0..19+ " + Arrays.toString(hist));
        long boN = 0, boD = 0, biN = 0, biD = 0;
        for (int i = 0; i < qn; i++) for (int k = 0; k < qn; k++) {
            double t = tw(x0 + i * 4 + 2, z0 + k * 4 + 2, BAND); int j = i * qn + k;
            if (t == 0) { boN++; if (!bZ[j].equals(bV[j])) boD++; } else if (t == 1) { biN++; if (!bZ[j].equals(bA[j])) biD++; }
        }
        System.out.println("CHECK biomes outside == vanilla: differ " + boD + "/" + boN + "; inside (t=1) == amplified: differ " + biD + "/" + biN);
        // ocean biome on high ground check (the "ocean on a mountain top" failure)
        long oceanHigh = 0;
        for (int i = 0; i < qn; i++) for (int k = 0; k < qn; k++) { int j = i * qn + k; if (bZ[j].contains("ocean") && hZ[(i * 4 + 2) * size + k * 4 + 2] > 80) oceanHigh++; }
        System.out.println("CHECK ocean biome above y=80 in Z: " + oceanHigh);
        long inC = 0, inLand = 0, inOcean = 0, sumH = 0, maxH = -999, inQ = 0;
        for (int i = 0; i < size; i++) for (int k = 0; k < size; k++) if (tw(x0 + i, z0 + k, BAND) == 1) { inC++; int y = hZ[i * size + k]; sumH += y; maxH = Math.max(maxH, y); if (y >= 63) inLand++; }
        for (int i = 0; i < qn; i++) for (int k = 0; k < qn; k++) if (tw(x0 + i * 4 + 2, z0 + k * 4 + 2, BAND) == 1) { inQ++; if (bZ[i * qn + k].contains("ocean")) inOcean++; }
        if (TERR1) {   // review 8 2 criteria: by depth d (sea band = |d| <= 256, its flat middle |d| <= 64, inside = d > 256)
            long[] rn = new long[3], rland = new long[3], rsteep = new long[3], rpairs = new long[3], rocB = new long[3], rbq = new long[3]; long routN = 0, routD = 0;
            for (int i = 0; i + 1 < size; i++) for (int k = 0; k + 1 < size; k++) {
                double d = zone.columnDepth(x0 + i, z0 + k); int idx = i * size + k;
                if (d < -256 - 32) { routN++; if (hZ[idx] != hV[idx]) routD++; continue; }
                int rc = Math.abs(d) <= 64 ? 0 : d <= 256 ? 1 : 2;
                rn[rc]++; if (hZ[idx] >= 63) rland[rc]++;
                for (int j : new int[]{idx + size, idx + 1}) { rpairs[rc]++; if (Math.abs(hZ[j] - hZ[idx]) > 8) rsteep[rc]++; }
            }
            for (int i = 0; i < qn; i++) for (int k = 0; k < qn; k++) {
                double d = zone.columnDepth(x0 + i * 4 + 2, z0 + k * 4 + 2); if (d < -256 - 32) continue;
                int rc = Math.abs(d) <= 64 ? 0 : d <= 256 ? 1 : 2; rbq[rc]++; if (bZ[i * qn + k].contains("ocean")) rocB[rc]++;
            }
            String[] nm = {"sea band middle |d|<=64", "sea band ramps |d|<=256", "inside d>256"};
            for (int rc = 0; rc < 3; rc++) if (rn[rc] > 0) System.out.printf("CHECK %s: columns above sea %.2f%% of %d, rsteep rpairs (>8) %.3f%%, ocean biomes %d/%d%n",
                    nm[rc], rland[rc] * 100.0 / rn[rc], rn[rc], rsteep[rc] * 100.0 / rpairs[rc], rocB[rc], rbq[rc]);
            System.out.println("CHECK outside the sea band (d < -288) == vanilla: differ " + routD + "/" + routN);
        }
        if (inC > 0) System.out.printf("CHECK inside (t=1): land %.1f%% of %d columns, mean ground %.0f, max %d; ocean biome %d/%d%n", inLand * 100.0 / inC, inC, sumH * 1.0 / inC, maxH, inOcean, inQ);
        raw(new File(out, "h-vanilla.bin"), hV); raw(new File(out, "h-amplified.bin"), hA); raw(new File(out, "h-zone.bin"), hZ);
        try (PrintWriter w = new PrintWriter(new File(out, "biomes.tsv"))) { w.println(x0 + "\t" + z0 + "\t" + size); for (int i = 0; i < bV.length; i++) w.println(bV[i] + "\t" + bA[i] + "\t" + bZ[i]); }
        png(new File(out, "height-vanilla.png"), hV, null); png(new File(out, "height-zone.png"), hZ, null); png(new File(out, "height-amplified.png"), hA, null);
        diffPng(new File(out, "diff-zone-vs-vanilla.png"), hZ, hV);
        biomePng(new File(out, "biome-vanilla.png"), bV); biomePng(new File(out, "biome-zone.png"), bZ);
        timing(V, Z, A);
    }

    static DensityFunction b(DensityFunction o, DensityFunction i) { return new ZoneBlendFunction(o, i, 192, 64, Double.NaN); }

    /** TERR-0 style weight from the depth (bench only; the game uses ZoneBlendFunction's ramps). */
    static double tw(int x, int z, double band) {
        double d = zone.columnDepth(x, z);
        if (d <= 0) return 0; if (d >= band) return 1; double q = d / band; return q * q * (3 - 2 * q);
    }

    static Gen gen(String name, NoiseGeneratorSettings s, long seed, boolean zoned) {
        Holder<NoiseGeneratorSettings> h = Holder.direct(s);
        BiomeSource bs = MultiNoiseBiomeSource.createFromPreset(P.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        return new Gen(name, new NoiseBasedChunkGenerator(bs, h), RandomState.create(s, P.lookupOrThrow(Registries.NOISE), seed), bs, zoned);
    }

    static synchronized void use(Gen g) { }

    static Registry<Biome> BIOMES;
    static final Map<String, double[]> CHUNK_MS = new ConcurrentHashMap<>();

    /** Heights for one variant from whole chunks (fill_from_noise into a throwaway proto chunk, as the game's NOISE step);
     *  the zone is set for the zoned variant only (one variant at a time). Also records each chunk's fill time. */
    static short[] heights(Gen g, int step) throws Exception {
        ZoneTerrain.set(g.zoned ? zone : null);
        if (BIOMES == null) {
            MappedRegistry<Biome> reg = new MappedRegistry<>(Registries.BIOME, com.mojang.serialization.Lifecycle.stable());
            P.lookupOrThrow(Registries.BIOME).listElements().forEach(h -> reg.register(h.key(), h.value(), com.mojang.serialization.Lifecycle.stable()));
            BIOMES = reg;
        }
        short[] h = new short[size * size];
        int n = size / 16;
        double[] ms = new double[n * n];
        ExecutorService ex = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
        List<Future<?>> fs = new ArrayList<>();
        long t0 = System.nanoTime();
        for (int ci0 = 0; ci0 < n; ci0++) {
            final int ci = ci0;
            fs.add(ex.submit(() -> {
                for (int ck = 0; ck < n; ck++) {
                    if (step > 1 && (ci % step != 0 || ck % step != 0)) continue;
                    net.minecraft.world.level.ChunkPos pos = new net.minecraft.world.level.ChunkPos((x0 >> 4) + ci, (z0 >> 4) + ck);
                    net.minecraft.world.level.chunk.ProtoChunk c = new net.minecraft.world.level.chunk.ProtoChunk(pos, net.minecraft.world.level.chunk.UpgradeData.EMPTY, H, BIOMES, null);
                    long s0 = System.nanoTime();
                    // no structures offline: an empty beardifier instead of a structure manager; same fluid picker as the generator
                    NoiseGeneratorSettings st = g.gen.generatorSettings().value();
                    Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState());
                    Aquifer.FluidStatus water = new Aquifer.FluidStatus(st.seaLevel(), st.defaultFluid());
                    Aquifer.FluidPicker picker = (x, y, z) -> y < Math.min(-54, st.seaLevel()) ? lava : water;
                    c.getOrCreateNoiseChunk(ca -> NoiseChunk.forChunk(ca, g.rs, new Beardifier(new it.unimi.dsi.fastutil.objects.ObjectArrayList<Beardifier.Rigid>().iterator(),
                            new it.unimi.dsi.fastutil.objects.ObjectArrayList<net.minecraft.world.level.levelgen.structure.pools.JigsawJunction>().iterator()), st, picker, net.minecraft.world.level.levelgen.blending.Blender.empty()));
                    try {
                        g.gen.fillFromNoise(Runnable::run, net.minecraft.world.level.levelgen.blending.Blender.empty(), g.rs, null, c).get();
                    } catch (Exception e) { throw new RuntimeException(e); }
                    ms[ci * n + ck] = (System.nanoTime() - s0) / 1e6;
                    for (int i = 0; i < 16; i++) for (int k = 0; k < 16; k++)
                        h[(ci * 16 + i) * size + ck * 16 + k] = (short) c.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, i, k);
                }
            }));
        }
        try { for (Future<?> f : fs) f.get(); } finally { ex.shutdownNow(); }
        CHUNK_MS.put(g.name, ms);
        System.out.printf("heights %s chunk step %d: %.1f s%n", g.name, step, (System.nanoTime() - t0) / 1e9);
        return h;
    }

    /** Biome per quart cell at ground level (h null: at y 64). */
    static String[] biomes(Gen g, short[] h) {
        ZoneTerrain.set(g.zoned ? zone : null);
        int qn = size / 4; String[] r = new String[qn * qn];
        for (int i = 0; i < qn; i++) for (int k = 0; k < qn; k++) {
            int y = h == null ? 64 : h[(i * 4 + 2) * size + k * 4 + 2];
            Holder<Biome> b = g.biomes.getNoiseBiome((x0 >> 2) + i, y >> 2, (z0 >> 2) + k, g.rs.sampler());
            r[i * qn + k] = b.unwrapKey().map(key -> key.location().getPath()).orElse("?");
        }
        return r;
    }

    /** Card 4: mean fill_from_noise time per chunk by zone class of the chunk (all 256 columns t=0 / mixed / t=1), Z vs V. */
    static void timing(Gen V, Gen Z, Gen A) {
        double[] v = CHUNK_MS.get("V"), z = CHUNK_MS.get("Z"), a = CHUNK_MS.get("A");
        int n = size / 16; double[][] sum = new double[3][3]; int[] cnt = new int[3];
        for (int ci = 0; ci < n; ci++) for (int ck = 0; ck < n; ck++) {
            int bx = x0 + ci * 16, bz = z0 + ck * 16; boolean any0 = false, any1 = false, mid = false;
            for (int i = 0; i < 16; i += 3) for (int k = 0; k < 16; k += 3) { double t = tw(bx + i, bz + k, BAND); if (t == 0) any0 = true; else if (t == 1) any1 = true; else mid = true; }
            int cls = any0 && !any1 && !mid ? 0 : any1 && !any0 && !mid ? 2 : 1;
            if (TERR1) { double dmin = 1e9, dmax = -1e9; for (int i = 0; i < 16; i += 5) for (int k = 0; k < 16; k += 5) { double d = zone.columnDepth(bx + i, bz + k); dmin = Math.min(dmin, d); dmax = Math.max(dmax, d); }
                cls = dmax < -288 ? 0 : dmin > 288 ? 2 : 1; cnt[cls]++; sum[cls][0] += v[ci * n + ck]; sum[cls][1] += z[ci * n + ck]; sum[cls][2] += a[ci * n + ck]; continue; }
            if (cls == 0 && (zone.columnDepth(bx + 8, bz + 8) < -64)) { } else if (cls == 0) continue;   // outside: only well away from the band
            cnt[cls]++; sum[cls][0] += v[ci * n + ck]; sum[cls][1] += z[ci * n + ck]; sum[cls][2] += a[ci * n + ck];
        }
        String[] names = {"outside", "band", "inside"};
        for (int c = 0; c < 3; c++) if (cnt[c] > 0)
            System.out.printf("TIMING %s (%d chunks, 4 threads): vanilla %.2f ms, zone %.2f ms (x%.2f), amplified %.2f ms%n", names[c], cnt[c], sum[c][0] / cnt[c], sum[c][1] / cnt[c], sum[c][1] / sum[c][0], sum[c][2] / cnt[c]);
    }

    static void raw(File f, short[] h) throws IOException {
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))) { for (short v : h) o.writeShort(v); }
    }

    static void png(File f, short[] h, int[] unused) throws IOException {
        int s = size / 2; BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < s; i++) for (int k = 0; k < s; k++) {
            int y = h[(i * 2) * size + k * 2];
            int rgb;
            if (y < 62) { int d = Math.max(0, Math.min(255, 140 + (y - 62) * 3)); rgb = (d / 4 << 16) | (d / 2 << 8) | d; }
            else { int v = Math.max(0, Math.min(255, (y - 62) * 255 / 200)); rgb = (v << 16) | (Math.min(255, 60 + v) << 8) | v; }
            if (Math.abs(zone.depth(x0 + i * 2, z0 + k * 2)) < 1.5) rgb = 0xff3030;
            img.setRGB(i, k, rgb);
        }
        ImageIO.write(img, "png", f);
    }

    static void diffPng(File f, short[] a, short[] b) throws IOException {
        int s = size / 2; BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < s; i++) for (int k = 0; k < s; k++) {
            int d = a[(i * 2) * size + k * 2] - b[(i * 2) * size + k * 2];
            int v = Math.min(255, Math.abs(d) * 2);
            img.setRGB(i, k, d == 0 ? 0x202020 : d > 0 ? (v << 16) | 0x2020 : 0x2020 | v);
        }
        ImageIO.write(img, "png", f);
    }

    static void biomePng(File f, String[] b) throws IOException {
        int qn = size / 4; BufferedImage img = new BufferedImage(qn, qn, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < qn; i++) for (int k = 0; k < qn; k++) {
            String n = b[i * qn + k];
            int rgb = n.contains("ocean") ? 0x2050c0 : n.contains("river") ? 0x40a0ff : (int) ((n.hashCode() * 2654435761L >>> 8) & 0xffffff) | 0x404040;
            if (Math.abs(zone.depth(x0 + i * 4 + 2, z0 + k * 4 + 2)) < 2.5) rgb = 0xff0000;
            img.setRGB(i, k, rgb);
        }
        ImageIO.write(img, "png", f);
    }
}
