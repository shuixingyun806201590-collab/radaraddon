import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * TERR-1 offline bench (card 3.5 / 4). The real 1.20.1 generator; V = vanilla overworld, Z = vanilla overworld whose
 * {@code overworld/continents} and {@code overworld/erosion} are wrapped in {@code radaraddon:zone_field} exactly as the pack
 * does (flat_cache outermost). The zone is ZONE-1's default for the seed ({@link CampaignSingleZone#shape(long)}), tabulated by
 * {@link ZoneDistanceTable} like the server does.
 * <pre>
 * java Terr1Bench full &lt;seed&gt; &lt;outDir&gt;      overview (32-block grid over the zone box + 1024), 4 detail tiles, table, raw values
 * java Terr1Bench mut  &lt;seed&gt; &lt;outDir&gt;      quick: 1 crossing + 1 interior tile, raw values, table (for mutation runs)
 * java Terr1Bench spawn &lt;seed&gt;...          spawn point per seed with the pack on
 * -Dterr1.mut=center   build the table from the distance to the zone centre minus the equal-area radius (mutation 4)
 * -Dterr1.grid=32      overview grid
 * </pre>
 * Prints CHECK lines (PASS/FAIL against card 4) and writes PNGs.
 */
public class Terr1Bench {
    static final LevelHeightAccessor H = LevelHeightAccessor.create(-64, 384);
    static final int SEA = 63, TILE = 512;
    static HolderLookup.Provider P;
    static Registry<Biome> BIOMES;
    static Gen V, Z;
    static double[] XS, ZS;
    static ZoneDistanceTable TABLE;
    static final List<String> FAILS = new ArrayList<>();

    record Gen(String name, NoiseBasedChunkGenerator gen, RandomState rs, BiomeSource biomes) {}

    public static void main(String[] a) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        P = VanillaRegistries.createLookup();
        MappedRegistry<Biome> reg = new MappedRegistry<>(Registries.BIOME, com.mojang.serialization.Lifecycle.stable());
        P.lookupOrThrow(Registries.BIOME).listElements().forEach(h -> reg.register(h.key(), h.value(), com.mojang.serialization.Lifecycle.stable()));
        BIOMES = reg;
        String mode = a[0];
        if (mode.equals("spawn")) {
            for (int i = 1; i < a.length; i++) spawn(Long.parseLong(a[i]));
            summary();
            return;
        }
        long seed = Long.parseLong(a[1]);
        if (mode.equals("core")) { setup(seed); coreScan(Integer.getInteger("terr1.grid", 32)); summary(); return; }
        if (mode.equals("cmp")) { setup(seed); compare(a[2].equals("Z") ? Z : V, new File(a[3])); summary(); return; }
        File out = new File(a[2]); out.mkdirs();
        setup(seed);
        if (mode.equals("full")) {
            tableCheck(seed, 100_000);
            rawValues(seed, 100_000);
            offIdentity(seed);
            overview(seed, out);
            detail(seed, out, false);
        } else {
            tableCheck(seed, 100_000);
            rawValues(seed, 100_000);
            detail(seed, out, true);
        }
        summary();
    }

    static void summary() {
        System.out.println(FAILS.isEmpty() ? "SUMMARY all checks PASS" : "SUMMARY FAIL " + FAILS);
    }

    static void check(String name, boolean ok, String detail) {
        System.out.println("CHECK " + (ok ? "PASS " : "FAIL ") + name + ": " + detail);
        if (!ok) FAILS.add(name);
    }

    // ------------------------------------------------------------------ setup

    static void setup(long seed) {
        CampaignSingleZone.Shape s = CampaignSingleZone.shape(seed);
        XS = s.xs(); ZS = s.zs();
        ZoneDistanceTable.Source src = s::signedDistance;
        if ("center".equals(System.getProperty("terr1.mut"))) {
            double r = Math.sqrt(s.area / Math.PI), cx = s.cx, cz = s.cz;
            src = (x, z) -> Math.hypot(x - cx, z - cz) - r;
            System.out.println("MUTATION table from centre distance, r " + (int) r);
        }
        long t0 = System.nanoTime();
        TABLE = ZoneDistanceTable.build(XS, ZS, src);
        System.out.printf("TERR1 seed %d zone centre (%.0f,%.0f) area %.1f km2 near %.0f; %s; built in %.0f ms%n", seed, s.cx, s.cz, s.area / 1e6, s.near,
                TABLE, (System.nanoTime() - t0) / 1e6);
        ZoneTerrain.set(TABLE);
        var ns = P.lookupOrThrow(Registries.NOISE_SETTINGS);
        NoiseGeneratorSettings ow = ns.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        bindPack(false);
        V = gen("V", ow, seed);
        bindPack(true);
        Z = gen("Z", ow, seed);
        System.out.println("pack bound: continents " + Z.rs.router().continents().getClass().getSimpleName());
    }

    /** The pack's router. A data pack replaces the registry entries overworld/continents, erosion and offset, so every reference
     *  (router fields, offset/factor/jaggedness/depth, spline coordinates) sees the new value; here the same is done by rebinding
     *  the lookup's holders. The vanilla generator's RandomState is created before (it resolves holders when it is wired) and the
     *  originals are put back on every setup. */
    static final Map<ZoneFieldFunction.Role, DensityFunction> ORIGINAL = new EnumMap<>(ZoneFieldFunction.Role.class);

    static void bindPack(boolean on) {
        var df = P.lookupOrThrow(Registries.DENSITY_FUNCTION);
        for (ZoneFieldFunction.Role role : ZoneFieldFunction.Role.values()) {
            Holder.Reference<DensityFunction> h = df.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, new ResourceLocation("overworld/" + role.getSerializedName())));
            ORIGINAL.putIfAbsent(role, h.value());
            DensityFunction o = ORIGINAL.get(role);
            try {
                java.lang.reflect.Field f = Holder.Reference.class.getDeclaredField("value");
                f.setAccessible(true);
                f.set(h, on ? rewrap(o, role) : o);
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }
    }

    /** The pack's form: vanilla cache markers kept outermost (continents/erosion: flat_cache; offset: flat_cache(cache_2d)),
     *  zone_field right under them. */
    static DensityFunction rewrap(DensityFunction f, ZoneFieldFunction.Role role) {
        if (f instanceof DensityFunctions.MarkerOrMarked m) {
            DensityFunction in = rewrap(m.wrapped(), role);
            String t = ((Object) m.type()).toString();
            return switch (t) {
                case "FlatCache" -> DensityFunctions.flatCache(in);
                case "Cache2D" -> DensityFunctions.cache2d(in);
                case "CacheOnce" -> DensityFunctions.cacheOnce(in);
                case "CacheAllInCell" -> DensityFunctions.cacheAllInCell(in);
                case "Interpolated" -> DensityFunctions.interpolated(in);
                default -> throw new IllegalStateException(t);
            };
        }
        return new ZoneFieldFunction(role, f);
    }

    static Gen gen(String name, NoiseGeneratorSettings s, long seed) {
        BiomeSource bs = MultiNoiseBiomeSource.createFromPreset(P.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        return new Gen(name, new NoiseBasedChunkGenerator(bs, Holder.direct(s)), RandomState.create(s, P.lookupOrThrow(Registries.NOISE), seed), bs);
    }

    static double sd(double x, double z) { return CampaignSingleZone.signedDistance(XS, ZS, x, z); }

    static double[] box() {
        double x0 = 1e18, z0 = 1e18, x1 = -1e18, z1 = -1e18;
        for (int i = 0; i < XS.length; i++) { x0 = Math.min(x0, XS[i]); x1 = Math.max(x1, XS[i]); z0 = Math.min(z0, ZS[i]); z1 = Math.max(z1, ZS[i]); }
        return new double[]{x0 - 1024, z0 - 1024, x1 + 1024, z1 + 1024};
    }

    // ------------------------------------------------------------------ table, raw values, identity

    static void tableCheck(long seed, int n) {
        Random r = new Random(seed ^ 0x7AB1E);
        double[] b = box();
        double worst = 0; int bad = 0, flagged = 0, signBad = 0;
        for (int i = 0; i < n; i++) {
            double x = b[0] + r.nextDouble() * (b[2] - b[0]), z = b[1] + r.nextDouble() * (b[3] - b[1]);
            double t = TABLE.distance(x, z), s = sd(x, z);
            if (TABLE.flagged(x, z)) { flagged++; if (Math.abs(s) <= ZoneDistanceTable.FAR || Math.signum(s) != Math.signum(t)) signBad++; continue; }
            double e = Math.abs(t - Math.max(-ZoneDistanceTable.CLAMP, Math.min(ZoneDistanceTable.CLAMP, s)));
            worst = Math.max(worst, e);
            if (e >= 4) bad++;
        }
        check("table vs signedDistance (< 4, card v3) and memory <= 16 MB", bad == 0 && signBad == 0 && TABLE.bytes() <= 16L << 20, String.format("%d random points in the zone box +1024: max error %.3f, >=4: %d; flagged (far) %d, of which wrong side or nearer than %d: %d",
                n, worst, bad, flagged, ZoneDistanceTable.FAR, signBad) + String.format("; table %.1f MB", TABLE.bytes() / 1048576.0));
    }

    /** Raw continentalness and erosion, Z vs V, at random points outside the band (d >= 256): must be bit-identical. */
    static void rawValues(long seed, int n) {
        Random r = new Random(seed ^ 0x5A5);
        double[] b = box();
        int cnt = 0, diff = 0;
        NoiseRouter rv = V.rs.router(), rz = Z.rs.router();
        while (cnt < n) {
            int x = (int) (b[0] - 2048 + r.nextDouble() * (b[2] - b[0] + 4096)), z = (int) (b[1] - 2048 + r.nextDouble() * (b[3] - b[1] + 4096));
            if (sd(x, z) < ZoneFieldConstants.OUTER + 2) continue;
            cnt++;
            DensityFunction.SinglePointContext c = new DensityFunction.SinglePointContext(x, 0, z);
            if (Double.doubleToRawLongBits(rv.continents().compute(c)) != Double.doubleToRawLongBits(rz.continents().compute(c))
                    || Double.doubleToRawLongBits(rv.erosion().compute(c)) != Double.doubleToRawLongBits(rz.erosion().compute(c))) diff++;
        }
        check("outside band raw values == vanilla", diff == 0, diff + "/" + cnt + " points (d >= 258) differ in continentalness or erosion bits");
    }

    /** Pack router with no zone (table null) vs vanilla: identical heights on two tiles. */
    static void offIdentity(long seed) throws Exception {
        ZoneTerrain.set(null);
        double[][] t = tiles();
        long n = 0, d = 0;
        for (int i = 0; i < 2; i++) {
            Tile a = tile(V, (int) t[i][0], (int) t[i][1]), b = tile(Z, (int) t[i][0], (int) t[i][1]);
            for (int k = 0; k < a.h.length; k++) { n++; if (a.h[k] != b.h[k]) d++; }
            for (int k = 0; k < a.biome.length; k++) { n++; if (!a.biome[k].equals(b.biome[k])) d++; }
        }
        ZoneTerrain.set(TABLE);
        check("pack router without a zone == vanilla", d == 0, d + "/" + n + " heights+biomes differ (2 tiles)");
    }

    // ------------------------------------------------------------------ overview

    static void overview(long seed, File out) throws Exception {
        int g = Integer.getInteger("terr1.grid", 32);
        double[] b = box();
        int x0 = (int) Math.floor(b[0] / g) * g, z0 = (int) Math.floor(b[1] / g) * g;
        int nx = (int) ((b[2] - x0) / g) + 1, nz = (int) ((b[3] - z0) / g) + 1;
        System.out.printf("overview %d x %d columns, grid %d, x %d.. z %d..%n", nx, nz, g, x0, z0);
        short[][] hh = new short[2][];
        String[][] bb = new String[2][];
        Gen[] gens = {V, Z};
        for (int v = 0; v < 2; v++) {
            Gen gen = gens[v];
            short[] h = new short[nx * nz]; String[] bi = new String[nx * nz];
            long t0 = System.nanoTime();
            parallel(nx, i -> {
                for (int k = 0; k < nz; k++) {
                    int x = x0 + i * g, z = z0 + k * g;
                    int y = gen.gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, H, gen.rs) - 1;
                    h[i * nz + k] = (short) y;
                    bi[i * nz + k] = biome(gen, x, y, z);
                }
            });
            System.out.printf("overview %s %.0f s%n", gen.name, (System.nanoTime() - t0) / 1e9);
            hh[v] = h; bb[v] = bi;
        }
        long outN = 0, outHD = 0, outBD = 0, coreN = 0, coreDry = 0, coreNonOcean = 0, coreMush = 0, inN = 0, inNR = 0, inRiver = 0, inDry = 0, bandMush = 0;
        Map<String, Integer> inBiomes = new TreeMap<>(), inBiomesV = new TreeMap<>();
        for (int i = 0; i < nx; i++) for (int k = 0; k < nz; k++) {
            int j = i * nz + k; double d = sd(x0 + i * g, z0 + k * g);
            String bz = bb[1][j];
            if (Math.abs(d) <= 256 && bz.equals("mushroom_fields")) bandMush++;
            if (d > 256) { outN++; if (hh[0][j] != hh[1][j]) outHD++; if (!bb[0][j].equals(bz)) outBD++; }
            if (Math.abs(d) <= 64) { coreN++; if (hh[1][j] >= SEA - 1) coreDry++; if (!ocean(biome(Z, x0 + i * g, SEA, z0 + k * g))) { coreNonOcean++; System.out.printf("NONOCEAN core %s at %d,%d ground y %d (vanilla there: %s)%n", bz, x0 + i * g, z0 + k * g, hh[1][j], bb[0][j]); } if (bz.equals("mushroom_fields")) coreMush++; }
            if (d < -384) { inN++; if (bz.contains("river")) inRiver++; else { inNR++; if (hh[1][j] >= SEA - 1) inDry++; } inBiomes.merge(bz, 1, Integer::sum); inBiomesV.merge(bb[0][j], 1, Integer::sum); }
        }
        check("overview: outside (d > 256) == vanilla", outHD == 0 && outBD == 0, String.format("heights differ %d, biomes differ %d of %d columns", outHD, outBD, outN));
        check("overview: band core (|d| <= 64) above sea < 1%", coreDry * 100.0 / coreN < 1, String.format("%d/%d = %.3f%%", coreDry, coreN, coreDry * 100.0 / coreN));
        check("overview: band core biomes (at y63) all ocean", coreNonOcean == 0, coreNonOcean + "/" + coreN + " not ocean");
        check("overview: no mushroom fields in the band (|d| <= 256)", bandMush == 0, bandMush + " columns");
        check("overview: inside (d < -384) non-river above sea >= 95%", inDry * 100.0 / inNR >= 95, String.format("%d/%d = %.2f%%", inDry, inNR, inDry * 100.0 / inNR));
        check("overview: inside river biome columns <= 13%", inRiver * 100.0 / inN <= 13, String.format("%d/%d = %.2f%%", inRiver, inN, inRiver * 100.0 / inN));
        report("overview inside biomes (pack)", inBiomes, inN);
        report("overview inside biomes (vanilla same place)", inBiomesV, inN);
        // images: height and biome, vanilla and pack, border marked
        for (int v = 0; v < 2; v++) {
            BufferedImage img = new BufferedImage(nx * 2, nz, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < nx; i++) for (int k = 0; k < nz; k++) {
                int j = i * nz + k; double d = sd(x0 + i * g, z0 + k * g); boolean line = Math.abs(d) < g * 0.6 || Math.abs(Math.abs(d) - 256) < g * 0.5;
                img.setRGB(i, k, line ? (Math.abs(d) < g * 0.6 ? 0xff3030 : 0xffd000) : heightRgb(hh[v][j]));
                img.setRGB(nx + i, k, line ? (Math.abs(d) < g * 0.6 ? 0xff3030 : 0xffd000) : biomeRgb(bb[v][j]));
            }
            ImageIO.write(img, "png", new File(out, "overview-" + seed + "-" + (v == 0 ? "vanilla" : "pack") + ".png"));
        }
    }

    /** Biomes on the band core (|d| <= 64) only, at the overview grid: every one must be an ocean. */
    static void coreScan(int g) throws Exception {
        double[] b = box();
        int x0 = (int) Math.floor(b[0] / g) * g, z0 = (int) Math.floor(b[1] / g) * g;
        int nx = (int) ((b[2] - x0) / g) + 1, nz = (int) ((b[3] - z0) / g) + 1;
        AtomicLong n = new AtomicLong(), bad = new AtomicLong();
        Map<String, Integer> what = new ConcurrentHashMap<>();
        parallel(nx, i -> {
            for (int k = 0; k < nz; k++) {
                int x = x0 + i * g, z = z0 + k * g;
                if (Math.abs(sd(x, z)) > 64) continue;
                n.incrementAndGet();
                int y = Z.gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, H, Z.rs) - 1;
                String bz = biome(Z, x, y, z);
                if (!ocean(biome(Z, x, SEA, z))) { bad.incrementAndGet(); what.merge(bz, 1, Integer::sum); System.out.printf("NONOCEAN core %s at %d,%d ground y %d, surface-level biome %s%n", bz, x, z, y, biome(Z, x, SEA, z)); }
            }
        });
        check("core scan: band core biomes all ocean", bad.get() == 0, bad.get() + "/" + n.get() + " " + what);
    }

    static void report(String what, Map<String, Integer> m, long n) {
        long open = 0, river = 0;
        for (var e : m.entrySet()) { if (OPEN.contains(e.getKey())) open += e.getValue(); if (e.getKey().contains("river")) river += e.getValue(); }
        List<Map.Entry<String, Integer>> l = new ArrayList<>(m.entrySet()); l.sort((p, q) -> q.getValue() - p.getValue());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(12, l.size()); i++) sb.append(String.format("%s %.1f%%, ", l.get(i).getKey(), l.get(i).getValue() * 100.0 / n));
        System.out.printf("REPORT %s: open %.1f%%, river %.1f%%; top: %s%n", what, open * 100.0 / n, river * 100.0 / n, sb);
    }

    static final Set<String> OPEN = Set.of("plains", "sunflower_plains", "savanna", "savanna_plateau", "snowy_plains", "meadow");

    static boolean ocean(String b) { return b.contains("ocean"); }

    static String biome(Gen g, int x, int y, int z) {
        Holder<Biome> h = g.biomes.getNoiseBiome(x >> 2, y >> 2, z >> 2, g.rs.sampler());
        return h.unwrapKey().map(k -> k.location().getPath()).orElse("?");
    }

    // ------------------------------------------------------------------ detail tiles

    /** Tile origins (x, z, kind 0 crossing / 1 inside): crossings centred on the midpoints of the edge nearest the origin and the
     *  one opposite; interiors at points whose whole tile is deeper than 384. */
    static double[][] tiles() {
        int best = 0; double bd = 1e18;
        for (int i = 0; i < 12; i++) { int j = (i + 1) % 12; double mx = (XS[i] + XS[j]) / 2, mz = (ZS[i] + ZS[j]) / 2; double d = Math.hypot(mx, mz); if (d < bd) { bd = d; best = i; } }
        double[][] t = new double[4][];
        for (int n = 0; n < 2; n++) {
            int i = (best + n * 6) % 12, j = (i + 1) % 12;
            t[n] = new double[]{align((XS[i] + XS[j]) / 2 - TILE / 2.0), align((ZS[i] + ZS[j]) / 2 - TILE / 2.0), 0};
        }
        double[] c = CampaignSingleZone.centroid(XS, ZS);
        List<double[]> cand = new ArrayList<>();
        for (double f = 0; f <= 0.9; f += 0.05) for (int v = 0; v < 12; v++) {
            double x = c[0] + (XS[v] - c[0]) * f, z = c[1] + (ZS[v] - c[1]) * f;
            double ox = align(x - TILE / 2.0), oz = align(z - TILE / 2.0);
            if (deepTile(ox, oz)) cand.add(new double[]{ox, oz, 1});
        }
        // first interior: nearest the centroid; second: the candidate farthest from it
        cand.sort(Comparator.comparingDouble(p -> Math.hypot(p[0] - c[0], p[1] - c[1])));
        t[2] = cand.get(0);
        t[3] = cand.get(cand.size() - 1);
        return t;
    }

    static boolean deepTile(double ox, double oz) {
        for (int i = 0; i <= TILE; i += 32) for (int k = 0; k <= TILE; k += 32) if (sd(ox + i, oz + k) >= -384 - 24) return false;
        return true;
    }

    static double align(double v) { return Math.floor(v / 16) * 16; }

    static final class Tile {
        final int x0, z0; final short[] h = new short[TILE * TILE]; final boolean[] floating = new boolean[TILE * TILE];
        final String[] biome = new String[(TILE / 4) * (TILE / 4)]; final double[] chunkMs = new double[(TILE / 16) * (TILE / 16)];
        Tile(int x0, int z0) { this.x0 = x0; this.z0 = z0; }
        String biomeAt(int i, int k) { return biome[(i >> 2) * (TILE / 4) + (k >> 2)]; }
    }

    static Tile tile(Gen g, int x0, int z0) throws Exception {
        Tile t = new Tile(x0, z0);
        int n = TILE / 16;
        parallel(n * n, idx -> {
            int ci = idx / n, ck = idx % n;
            ProtoChunk c = new ProtoChunk(new ChunkPos((x0 >> 4) + ci, (z0 >> 4) + ck), UpgradeData.EMPTY, H, BIOMES, null);
            NoiseGeneratorSettings st = g.gen.generatorSettings().value();
            Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
            Aquifer.FluidStatus water = new Aquifer.FluidStatus(st.seaLevel(), st.defaultFluid());
            Aquifer.FluidPicker picker = (x, y, z) -> y < Math.min(-54, st.seaLevel()) ? lava : water;
            long s0 = System.nanoTime();
            // no structures offline: an empty beardifier instead of a structure manager (TK-024)
            c.getOrCreateNoiseChunk(ca -> NoiseChunk.forChunk(ca, g.rs, new Beardifier(new it.unimi.dsi.fastutil.objects.ObjectArrayList<Beardifier.Rigid>().iterator(),
                    new it.unimi.dsi.fastutil.objects.ObjectArrayList<net.minecraft.world.level.levelgen.structure.pools.JigsawJunction>().iterator()), st, picker, Blender.empty()));
            try { g.gen.fillFromNoise(Runnable::run, Blender.empty(), g.rs, null, c).get(); } catch (Exception e) { throw new RuntimeException(e); }
            t.chunkMs[idx] = (System.nanoTime() - s0) / 1e6;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int i = 0; i < 16; i++) for (int k = 0; k < 16; k++) {
                int top = c.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, i, k) - 1;
                int j = (ci * 16 + i) * TILE + ck * 16 + k;
                t.h[j] = (short) top;
                // floating: going down from the top solid, a run of >= 4 non-solid blocks at or above sea level with solid under it
                int gap = 0; boolean seenSolid = false, fl = false;
                for (int y = top; y >= SEA - 1 && !fl; y--) {
                    BlockState s = c.getBlockState(p.set(i, y, k));
                    boolean solid = !s.isAir() && s.getFluidState().isEmpty();
                    if (solid) { if (seenSolid && gap >= 4) fl = true; seenSolid = true; gap = 0; } else gap++;
                }
                t.floating[j] = fl;
            }
        });
        for (int i = 0; i < TILE / 4; i++) for (int k = 0; k < TILE / 4; k++)
            t.biome[i * (TILE / 4) + k] = biome(g, x0 + i * 4 + 2, t.h[(i * 4 + 2) * TILE + k * 4 + 2], z0 + k * 4 + 2);
        return t;
    }

    /** Steep-column share (inner 14x14 of each chunk, 4 neighbours, step >= 4) over random chunks deeper than 384 inside: vanilla, pack. */
    static double[] naturalSteep(long seed, int n) throws Exception {
        Random r = new Random(seed ^ 0x57EE9);
        double[] b = box();
        List<int[]> picks = new ArrayList<>();
        while (picks.size() < n) {
            int cx = (int) Math.floor((b[0] + r.nextDouble() * (b[2] - b[0])) / 16), cz = (int) Math.floor((b[1] + r.nextDouble() * (b[3] - b[1])) / 16);
            if (sd(cx * 16 + 8, cz * 16 + 8) < -384 - 12) picks.add(new int[]{cx, cz});
        }
        long[] st = new long[2]; long[] cnt = new long[1];
        Gen[] gens = {V, Z};
        for (int v = 0; v < 2; v++) {
            Gen g = gens[v]; final int vv = v;
            AtomicLong steep = new AtomicLong(), all = new AtomicLong(), dry = new AtomicLong(), flat = new AtomicLong();
            parallel(picks.size(), i -> {
                ProtoChunk c = fill(g, picks.get(i)[0], picks.get(i)[1]);
                int[][] h = new int[16][16];
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) h[x][z] = c.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                for (int x = 1; x < 15; x++) for (int z = 1; z < 15; z++) {
                    all.incrementAndGet();
                    if (h[x][z] - 1 >= SEA - 1) dry.incrementAndGet();
                    if (Math.abs(h[x + 1][z] - h[x][z]) <= 1 && Math.abs(h[x - 1][z] - h[x][z]) <= 1 && Math.abs(h[x][z + 1] - h[x][z]) <= 1 && Math.abs(h[x][z - 1] - h[x][z]) <= 1) flat.incrementAndGet();
                    if (Math.abs(h[x + 1][z] - h[x][z]) >= 4 || Math.abs(h[x - 1][z] - h[x][z]) >= 4 || Math.abs(h[x][z + 1] - h[x][z]) >= 4 || Math.abs(h[x][z - 1] - h[x][z]) >= 4) steep.incrementAndGet();
                }
            });
            st[vv] = steep.get(); cnt[0] = all.get();
            System.out.printf("REPORT random interior chunks (%d) %s: above sea %.2f%%, step<=1 %.2f%%, steep %.3f%%%n", picks.size(), g.name, dry.get() * 100.0 / all.get(), flat.get() * 100.0 / all.get(), steep.get() * 100.0 / all.get());
        }
        return new double[]{st[0] * 100.0 / cnt[0], st[1] * 100.0 / cnt[0], n};
    }

    /** Container heights (x z OCEAN_FLOOR_WG per line) against the same chunks generated here. */
    static void compare(Gen g, File tsv) throws Exception {
        Map<Long, int[]> chunks = new LinkedHashMap<>();
        List<int[]> rows = new ArrayList<>();
        for (String l : java.nio.file.Files.readAllLines(tsv.toPath())) {
            String[] q = l.split("\t"); int[] r = {Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2])}; rows.add(r);
            chunks.putIfAbsent(ChunkPos.asLong(r[0] >> 4, r[1] >> 4), new int[]{r[0] >> 4, r[1] >> 4});
        }
        Map<Long, Integer> mine = new ConcurrentHashMap<>();
        List<int[]> list = new ArrayList<>(chunks.values());
        parallel(list.size(), i -> {
            int[] c = list.get(i);
            ProtoChunk pc = fill(g, c[0], c[1]);
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
                mine.put(BlockPos.asLong(c[0] * 16 + x, 0, c[1] * 16 + z), pc.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z));
        });
        int diff = 0;
        for (int[] r : rows) if (mine.get(BlockPos.asLong(r[0], 0, r[1])) != r[2]) diff++;
        check("container vs offline (" + g.name + ")", diff == 0 && rows.size() >= 16384, diff + "/" + rows.size() + " columns differ, " + list.size() + " chunks");
    }

    static ProtoChunk fill(Gen g, int cx, int cz) {
        ProtoChunk c = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, H, BIOMES, null);
        NoiseGeneratorSettings st = g.gen.generatorSettings().value();
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        Aquifer.FluidStatus water = new Aquifer.FluidStatus(st.seaLevel(), st.defaultFluid());
        Aquifer.FluidPicker picker = (x, y, z) -> y < Math.min(-54, st.seaLevel()) ? lava : water;
        c.getOrCreateNoiseChunk(ca -> NoiseChunk.forChunk(ca, g.rs, new Beardifier(new it.unimi.dsi.fastutil.objects.ObjectArrayList<Beardifier.Rigid>().iterator(),
                new it.unimi.dsi.fastutil.objects.ObjectArrayList<net.minecraft.world.level.levelgen.structure.pools.JigsawJunction>().iterator()), st, picker, Blender.empty()));
        try { g.gen.fillFromNoise(Runnable::run, Blender.empty(), g.rs, null, c).get(); } catch (Exception e) { throw new RuntimeException(e); }
        return c;
    }

    static boolean steep(Tile t, int i, int k) {
        int h = t.h[i * TILE + k];
        if (i > 0 && Math.abs(t.h[(i - 1) * TILE + k] - h) >= 4) return true;
        if (i + 1 < TILE && Math.abs(t.h[(i + 1) * TILE + k] - h) >= 4) return true;
        if (k > 0 && Math.abs(t.h[i * TILE + k - 1] - h) >= 4) return true;
        return k + 1 < TILE && Math.abs(t.h[i * TILE + k + 1] - h) >= 4;
    }

    static int maxStep(Tile t, int i, int k) {
        int h = t.h[i * TILE + k], m = 0;
        if (i > 0) m = Math.max(m, Math.abs(t.h[(i - 1) * TILE + k] - h));
        if (i + 1 < TILE) m = Math.max(m, Math.abs(t.h[(i + 1) * TILE + k] - h));
        if (k > 0) m = Math.max(m, Math.abs(t.h[i * TILE + k - 1] - h));
        if (k + 1 < TILE) m = Math.max(m, Math.abs(t.h[i * TILE + k + 1] - h));
        return m;
    }

    static void detail(long seed, File out, boolean quick) throws Exception {
        double[][] tl = tiles();
        int[] use = quick ? new int[]{0, 2} : new int[]{0, 1, 2, 3};
        // accumulators
        long outN = 0, outHD = 0, outBN = 0, outBD = 0;
        long coreN = 0, coreDry = 0, coreBN = 0, coreNonOcean = 0, mush = 0; Map<String, Integer> coreWhat = new TreeMap<>();
        long bandN = 0, bandFloatZ = 0, bandFloatV = 0, bandSteepZ = 0, bandSteepV = 0; long[] rampN = new long[3], rampSteep = new long[3];
        long inN = 0, inNR = 0, inRiverCols = 0, inDry = 0, inFlat = 0, inSteepZ = 0, inSteepV = 0, inChunks = 0, inChunkFlat = 0, inFloatZ = 0;
        long plN = 0, plFlat = 0, plChunks = 0, plChunkFlat = 0;
        double[] msV = new double[3], msZ = new double[3]; int[] msN = new int[3];
        Map<String, Integer> inB = new TreeMap<>(); long inBN = 0, inWetNonRiver = 0;
        List<BufferedImage> rowsZ = new ArrayList<>(), rowsV = new ArrayList<>();
        for (int u : use) {
            int x0 = (int) tl[u][0], z0 = (int) tl[u][1];
            Tile tv = tile(V, x0, z0), tz = tile(Z, x0, z0);
            System.out.printf("tile %d (%s) at %d,%d: centre d %.0f%n", u, u < 2 ? "crossing" : "inside", x0, z0, sd(x0 + 256, z0 + 256));
            for (int i = 0; i < TILE; i++) for (int k = 0; k < TILE; k++) {
                int j = i * TILE + k; double d = sd(x0 + i, z0 + k);
                if (d > 256) { outN++; if (tv.h[j] != tz.h[j]) outHD++; }
                if (Math.abs(d) <= 64) { coreN++; if (tz.h[j] >= SEA - 1) coreDry++; }
                if (Math.abs(d) <= 256) { bandN++; if (tz.floating[j]) bandFloatZ++; if (tv.floating[j]) bandFloatV++; if (steep(tz, i, k)) bandSteepZ++; if (steep(tv, i, k)) bandSteepV++; { int rc = d > 64 ? 0 : d >= -64 ? 1 : 2; rampN[rc]++; if (steep(tz, i, k)) rampSteep[rc]++; } if (tz.biomeAt(i, k).equals("mushroom_fields")) mush++; }
                if (d < -384) {
                    inN++; boolean riv = tz.biomeAt(i, k).contains("river");
                    if (riv) inRiverCols++; else { inNR++; if (tz.h[j] >= SEA - 1) inDry++; else inWetNonRiver++; }
                    if (maxStep(tz, i, k) <= 1) inFlat++;
                    if (steep(tz, i, k)) inSteepZ++; if (steep(tv, i, k)) inSteepV++; if (tz.floating[j]) inFloatZ++;
                }
                String bv = tv.biomeAt(i, k);
                if (bv.equals("plains") || bv.equals("sunflower_plains")) { plN++; if (maxStep(tv, i, k) <= 1) plFlat++; }
            }
            for (int qi = 0; qi < TILE / 4; qi++) for (int qk = 0; qk < TILE / 4; qk++) {
                int x = x0 + qi * 4 + 2, z = z0 + qk * 4 + 2; double d = sd(x, z); String bz = tz.biome[qi * (TILE / 4) + qk];
                if (d > 256) { outBN++; if (!bz.equals(tv.biome[qi * (TILE / 4) + qk])) outBD++; }
                if (Math.abs(d) <= 64) { coreBN++; if (!ocean(biome(Z, x, SEA, z))) { coreNonOcean++; coreWhat.merge(bz + "@y" + tz.h[(qi * 4 + 2) * TILE + qk * 4 + 2] + "/sea:" + biome(Z, x, SEA, z), 1, Integer::sum); } }
                if (d < -384) { inBN++; inB.merge(bz, 1, Integer::sum); }
            }
            int n = TILE / 16;
            for (int ci = 0; ci < n; ci++) for (int ck = 0; ck < n; ck++) {
                int lo = 9999, hi = -9999, loV = 9999, hiV = -9999; boolean deep = true, allPlains = true;
                for (int i = 0; i < 16; i++) for (int k = 0; k < 16; k++) {
                    int ii = ci * 16 + i, kk = ck * 16 + k, j = ii * TILE + kk;
                    lo = Math.min(lo, tz.h[j]); hi = Math.max(hi, tz.h[j]); loV = Math.min(loV, tv.h[j]); hiV = Math.max(hiV, tv.h[j]);
                    if (sd(x0 + ii, z0 + kk) >= -384) deep = false;
                    String bv = tv.biomeAt(ii, kk); if (!bv.equals("plains") && !bv.equals("sunflower_plains")) allPlains = false;
                }
                if (deep) { inChunks++; if (hi - lo <= 12) inChunkFlat++; }
                if (allPlains) { plChunks++; if (hiV - loV <= 12) plChunkFlat++; }
                double dc = sd(x0 + ci * 16 + 8, z0 + ck * 16 + 8);
                int cls = dc > 256 + 23 ? 0 : dc < -256 - 23 ? 2 : 1;
                msV[cls] += tv.chunkMs[ci * n + ck]; msZ[cls] += tz.chunkMs[ci * n + ck]; msN[cls]++;
            }
            rowsZ.add(tileImage(tz)); rowsV.add(tileImage(tv));
        }
        String tag = quick ? "quick " : "";
        check(tag + "detail: outside (d > 256) == vanilla", outHD == 0 && outBD == 0, String.format("heights differ %d/%d, biomes differ %d/%d", outHD, outN, outBD, outBN));
        check(tag + "detail: band core above sea < 1%", coreDry * 100.0 / Math.max(1, coreN) < 1, String.format("%d/%d = %.3f%%", coreDry, coreN, coreDry * 100.0 / Math.max(1, coreN)));
        check(tag + "detail: band core biomes (at y63) all ocean", coreNonOcean == 0, coreNonOcean + "/" + coreBN + " quart cells not ocean " + coreWhat);
        check(tag + "detail: no mushroom fields in the band", mush == 0, mush + " columns");
        check(tag + "detail: band floating share <= pack-off same place", bandFloatZ <= bandFloatV, String.format("pack %d (%.3f%%) vs off %d (%.3f%%) of %d", bandFloatZ, bandFloatZ * 100.0 / Math.max(1, bandN), bandFloatV, bandFloatV * 100.0 / Math.max(1, bandN), bandN));
        double[] nat = naturalSteep(seed, quick ? 32 : 64);
        double bandSteep = bandSteepZ * 100.0 / Math.max(1, bandN), inSteepNatV = inSteepV * 100.0 / Math.max(1, inN), inSteepNatZ = inSteepZ * 100.0 / Math.max(1, inN);
        check(tag + "detail: band steep share <= pack-off same place", bandSteepZ <= bandSteepV, String.format("band %.3f%% (outer ramp %.3f%%, core %.3f%%, inner ramp %.3f%%; vanilla same place %.3f%%); inside natural (vanilla, %d random interior chunks) %.3f%%, pack there %.3f%%; inside tiles vanilla %.3f%%, pack %.3f%%", bandSteep,
                rampSteep[0] * 100.0 / Math.max(1, rampN[0]), rampSteep[1] * 100.0 / Math.max(1, rampN[1]), rampSteep[2] * 100.0 / Math.max(1, rampN[2]), bandSteepV * 100.0 / Math.max(1, bandN), (int) nat[2], nat[0], nat[1], inSteepNatV, inSteepNatZ));
        check(tag + "detail: inside non-river above sea >= 95%", inDry * 100.0 / Math.max(1, inNR) >= 95, String.format("%d/%d = %.2f%% (wet, not river: %d)", inDry, inNR, inDry * 100.0 / Math.max(1, inNR), inWetNonRiver));
        check(tag + "detail: inside river biome columns <= 13%", inRiverCols * 100.0 / Math.max(1, inN) <= 13, String.format("%d/%d = %.2f%%", inRiverCols, inN, inRiverCols * 100.0 / Math.max(1, inN)));
        check(tag + "detail: inside 4-neighbour step <= 1 >= 85%", inFlat * 100.0 / Math.max(1, inN) >= 85, String.format("%.2f%%", inFlat * 100.0 / Math.max(1, inN)));
        check(tag + "detail: inside chunk range <= 12 >= 75%", inChunkFlat * 100.0 / Math.max(1, inChunks) >= 75, String.format("%d/%d = %.2f%%", inChunkFlat, inChunks, inChunkFlat * 100.0 / Math.max(1, inChunks)));
        System.out.printf("REPORT vanilla plains same seed (all tiles): step<=1 %.2f%% of %d columns; chunk range<=12 %d/%d = %.2f%%; inside floating (pack) %d%n",
                plFlat * 100.0 / Math.max(1, plN), plN, plChunkFlat, plChunks, plChunkFlat * 100.0 / Math.max(1, plChunks), inFloatZ);
        report(tag + "detail inside biomes (pack)", inB, inBN);
        String[] cn = {"outside", "band", "inside"};
        for (int c = 0; c < 3; c++) if (msN[c] > 0) System.out.printf("TIMING offline fill_from_noise %s (%d chunks): vanilla %.2f ms, pack %.2f ms (x%.2f)%n", cn[c], msN[c], msV[c] / msN[c], msZ[c] / msN[c], msZ[c] / msV[c]);
        if (!quick || Boolean.getBoolean("terr1.img")) { stack(rowsZ, new File(out, "detail-" + seed + "-pack.png")); stack(rowsV, new File(out, "detail-" + seed + "-vanilla.png")); }
    }

    /** One row per tile: height | biome | steep (orange) + floating (magenta) on grey; border red, band edge yellow; half scale. */
    static BufferedImage tileImage(Tile t) {
        int s = TILE / 2; BufferedImage img = new BufferedImage(s * 3 + 8, s, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < s; i++) for (int k = 0; k < s; k++) {
            int ii = i * 2, kk = k * 2, j = ii * TILE + kk; double d = sd(t.x0 + ii, t.z0 + kk);
            int mark = Math.abs(d) < 1.5 ? 0xff3030 : Math.abs(Math.abs(d) - 256) < 1.5 ? 0xffd000 : -1;
            img.setRGB(i, k, mark >= 0 ? mark : heightRgb(t.h[j]));
            img.setRGB(s + 4 + i, k, mark >= 0 ? mark : biomeRgb(t.biomeAt(ii, kk)));
            int v = t.floating[j] ? 0xff00ff : steep(t, ii, kk) ? 0xff8000 : t.h[j] < SEA - 1 ? 0x203050 : 0x606060;
            img.setRGB(2 * s + 8 + i, k, mark >= 0 ? mark : v);
        }
        return img;
    }

    static void stack(List<BufferedImage> rows, File f) throws IOException {
        int w = rows.get(0).getWidth(), h = rows.get(0).getHeight();
        BufferedImage img = new BufferedImage(w, (h + 4) * rows.size(), BufferedImage.TYPE_INT_RGB);
        for (int r = 0; r < rows.size(); r++) img.getGraphics().drawImage(rows.get(r), 0, r * (h + 4), null);
        ImageIO.write(img, "png", f);
    }

    static int heightRgb(int y) {
        if (y < SEA - 1) { int d = Math.max(0, Math.min(255, 150 + (y - 62) * 3)); return (d / 5 << 16) | (d / 2 << 8) | d; }
        int v = Math.max(0, Math.min(255, (y - 62) * 255 / 120));
        return (Math.min(255, 40 + v) << 16) | (Math.min(255, 110 + v / 2) << 8) | (40 + v * 3 / 4);
    }

    static int biomeRgb(String n) {
        if (n.contains("deep")) return 0x102870;
        if (n.contains("ocean")) return 0x2050c0;
        if (n.contains("river")) return 0x40a0ff;
        if (n.equals("mushroom_fields")) return 0xff00ff;
        if (n.equals("plains") || n.equals("sunflower_plains") || n.equals("meadow")) return 0x8db360;
        if (n.contains("savanna")) return 0xbdb25f;
        if (n.contains("snowy") || n.contains("frozen") || n.contains("ice")) return 0xe0f0ff;
        if (n.contains("desert") || n.contains("beach") || n.contains("badlands")) return 0xe8d890;
        if (n.contains("forest") || n.contains("taiga") || n.contains("jungle") || n.contains("grove")) return 0x2f6f2f;
        if (n.contains("peak") || n.contains("slope") || n.contains("hills") || n.contains("windswept")) return 0x909090;
        if (n.contains("swamp")) return 0x4c763c;
        return (int) ((n.hashCode() * 2654435761L >>> 8) & 0xffffff) | 0x404040;
    }

    // ------------------------------------------------------------------ spawn

    static void spawn(long seed) {
        setup(seed);
        BlockPos p = Z.rs.sampler().findSpawnPosition(), pv = V.rs.sampler().findSpawnPosition();
        double r = Math.hypot(p.getX(), p.getZ()), d = sd(p.getX(), p.getZ());
        // the game then looks for a grass block within about 11 chunks around it: count that slack (+176) against the limits
        check("spawn seed " + seed, r + 176 <= 2600 && d - 176 > 256, String.format("pack (%d,%d) %.0f from origin, %.0f from the border; vanilla (%d,%d)", p.getX(), p.getZ(), r, d, pv.getX(), pv.getZ()));
    }

    // ------------------------------------------------------------------ util

    interface IntTask { void run(int i) throws Exception; }

    static void parallel(int n, IntTask task) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) { final int ii = i; fs.add(ex.submit(() -> { task.run(ii); return null; })); }
        try { for (Future<?> f : fs) f.get(); } finally { ex.shutdownNow(); }
    }
}
