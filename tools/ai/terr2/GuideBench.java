import com.mojang.serialization.MapCodec;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Hybrid prototype: the vanilla 1.20.1 generator with its own noise, steered by a guide map (guide.py): continentalness and
 *  erosion pulled toward the guide, weirdness kept away from the vanilla river band, offset carved along our trunk rivers,
 *  temperature and humidity biased by wind / latitude. Output like ETRender.
 *  java GuideBench <seed> <guide.bin> <x0> <z0> <nx> <nz> <grid> <out.bin> */
public class GuideBench {
    static float GX0, GZ0, GC; static int GNX, GNZ;
    static float[] DC, ERO, RD, RW, VB, TB, WL, LF;
    static boolean CARVE = true, OFF = false;
    static final double B3D_CUT = Double.parseDouble(System.getProperty("b3dCut", "0.85"));
    // exact river course: points every 4 blocks, hashed in 96-block cells
    static float[] PXs, PZs, PW, PL; static java.util.HashMap<Long, int[]> HASH = new java.util.HashMap<>();
    static final int HC = 96;
    static long hk(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xffffffffL); }
    /** {distance, width, level} of the nearest river point within ~96 blocks, or null. */
    static float[] river(double x, double z) {
        int cx = (int) Math.floor(x / HC), cz = (int) Math.floor(z / HC); double best = 1e18; int bi = -1;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int[] l = HASH.get(hk(cx + dx, cz + dz)); if (l == null) continue;
            for (int i : l) { double d = (PXs[i] - x) * (PXs[i] - x) + (PZs[i] - z) * (PZs[i] - z); if (d < best) { best = d; bi = i; } }
        }
        return bi < 0 ? null : new float[]{(float) Math.sqrt(best), PW[bi], PL[bi]};
    }

    static float sample(float[] a, double x, double z, float outside) {
        double fx = (x - GX0) / GC - 0.5, fz = (z - GZ0) / GC - 0.5;
        int i = (int) Math.floor(fx), k = (int) Math.floor(fz);
        if (i < 0 || k < 0 || i >= GNX - 1 || k >= GNZ - 1) return outside;
        double tx = fx - i, tz = fz - k;
        float a00 = a[k * GNX + i], a10 = a[k * GNX + i + 1], a01 = a[(k + 1) * GNX + i], a11 = a[(k + 1) * GNX + i + 1];
        return (float) ((a00 * (1 - tx) + a10 * tx) * (1 - tz) + (a01 * (1 - tx) + a11 * tx) * tz);
    }

    static double lerp(double a, double b, double t) { return a + (b - a) * Math.max(0, Math.min(1, t)); }
    static double smooth(double e0, double e1, double x) { double t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0))); return t * t * (3 - 2 * t); }

    enum Role { CONT, ERO, RIDGE, OFFSET, TEMP, VEG, FINAL, B3D, ENTR }

    static double apply(Role r, double v, double x, double z) {
        if (OFF) return v;
        float dc = sample(DC, x, z, -5000f);
        switch (r) {
            case CONT: {
                double t;
                if (dc <= -1200) t = -0.75;
                else if (dc <= -150) t = lerp(-0.75, -0.2, (dc + 1200) / 1050);
                else if (dc <= 0) t = lerp(-0.2, -0.08, (dc + 150) / 150);
                else if (dc <= 500) t = lerp(-0.08, 0.12, dc / 500);
                else if (dc <= 3000) t = lerp(0.12, 0.35, (dc - 500) / 2500);
                else t = Math.min(0.5, 0.35 + 0.15 * (dc - 3000) / 5000);
                return t + 0.18 * v;
            }
            case ERO: return Math.max(-1, Math.min(1, sample(ERO, x, z, 0.4f) + 0.22 * v));
            case RIDGE: return dc > -200 ? Math.signum(v) * (0.2 + 0.8 * Math.abs(v)) : v;
            case OFFSET: {
                v += sample(LF, x, z, 0f) / 128.0;                       // plateau lift (blocks -> offset)
                if (!CARVE || dc < -250) return v;
                float[] rv = river(x, z);
                if (rv == null) return v;
                float rd = rv[0], rw = rv[1];
                double half = rw / 2, bank = 1.2 * rw + 20;
                if (rd >= half + bank) return v;
                float wl = rv[2];                                        // the river's water level here (blocks)
                if (wl < 63) wl = 63;
                double bedY = wl - (1 + Math.round(rw / 12.0));
                if (rd < half) return (bedY - 128) / 128.0;               // channel floor
                double s = smooth(half, half + bank, rd);
                return ((wl + 1 - 128) / 128.0) * (1 - s) + v * s;        // banks: one block above the water, easing back to the land
            }
            case TEMP: {
                double t = 0.5 * v + sample(TB, x, z, 0f);
                // dry country stays temperate (plains / steppe): no savanna, and no snow fields on the dry plateau
                return sample(VB, x, z, 0f) < -0.3 ? Math.max(-0.12, Math.min(0.18, t)) : t;
            }
            case FINAL: return v;                                        // handled with y in finalAt()
            case B3D: {                                                   // the only 3D shape noise: overhangs and floating rock come from it
                double k = smooth(-200, 200, dc);                         // 0 at sea .. 1 on land
                return v * (1 - B3D_CUT * k);
            }
            case ENTR: {                                                  // no cave mouths at the surface on the continent (their roofs are overhangs)
                double k = smooth(-200, 200, dc);
                return v + k * Math.max(0, 1.5 - v);
            }
            case VEG: return 0.45 * v + sample(VB, x, z, 0f);
        }
        return v;
    }

    /** The channel itself, cut in the final density so the game's small noise cannot fill it: air above the bed, rock below. */
    static double finalAt(double v, int x, int y, int z) {
        if (!CARVE || OFF) return v;
        float[] rv = river(x, z);
        if (rv == null) return v;
        double half = rv[1] / 2, wl = Math.max(63, rv[2]);
        if (rv[0] >= half) {
            // banks: rock up to one block above the water at the channel edge, falling 1 in 2 outward (an embankment where the land is lower)
            if (wl <= 63) return v;
            double top = wl + 1 - (rv[0] - half) * 0.5;
            return y <= top ? Math.max(v, 0.5) : v;
        }
        double bedY = wl - (1 + Math.round(rv[1] / 12.0));
        return y <= bedY ? Math.max(v, 0.5) : -1.0;
    }

    record Guide(Role role, DensityFunction input) implements DensityFunction {
        public double compute(FunctionContext c) {
            double v = input.compute(c);
            return role == Role.FINAL ? finalAt(v, c.blockX(), c.blockY(), c.blockZ()) : apply(role, v, c.blockX(), c.blockZ());
        }
        public void fillArray(double[] a, ContextProvider p) {
            input.fillArray(a, p);
            for (int i = 0; i < a.length; i++) { FunctionContext c = p.forIndex(i);
                a[i] = role == Role.FINAL ? finalAt(a[i], c.blockX(), c.blockY(), c.blockZ()) : apply(role, a[i], c.blockX(), c.blockZ()); }
        }
        public DensityFunction mapAll(Visitor v) { return v.apply(new Guide(role, input.mapAll(v))); }
        public double minValue() { return role == Role.OFFSET ? input.minValue() - 0.3 : -1.6; }
        public double maxValue() { return role == Role.OFFSET ? input.maxValue() : 1.6; }
        public KeyDispatchDataCodec<? extends DensityFunction> codec() { return KeyDispatchDataCodec.of(MapCodec.unit(this)); }
    }

    static DensityFunction rewrap(DensityFunction f, Role role) {
        if (f instanceof DensityFunctions.MarkerOrMarked m) {
            DensityFunction in = rewrap(m.wrapped(), role);
            return switch (((Object) m.type()).toString()) {
                case "FlatCache" -> DensityFunctions.flatCache(in);
                case "Cache2D" -> DensityFunctions.cache2d(in);
                case "CacheOnce" -> DensityFunctions.cacheOnce(in);
                case "CacheAllInCell" -> DensityFunctions.cacheAllInCell(in);
                case "Interpolated" -> DensityFunctions.interpolated(in);
                default -> throw new IllegalStateException("marker");
            };
        }
        return new Guide(role, f);
    }

    public static void main(String[] a) throws Exception {
        long seed = Long.parseLong(a[0]);
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(a[1])))) {
            GX0 = in.readFloat(); GZ0 = in.readFloat(); GNX = in.readInt(); GNZ = in.readInt(); GC = in.readFloat();
            float[][] arrs = new float[8][GNX * GNZ];
            for (float[] arr : arrs) for (int i = 0; i < arr.length; i++) arr[i] = in.readFloat();
            DC = arrs[0]; ERO = arrs[1]; RD = arrs[2]; RW = arrs[3]; VB = arrs[4]; TB = arrs[5]; WL = arrs[6]; LF = arrs[7];
        }
        boolean levels = a[2].equals("levels"), skip = levels || a[2].equals("columns");
        if (levels) CARVE = false;
        try (DataInputStream rin = new DataInputStream(new BufferedInputStream(new FileInputStream(new File(new File(a[1]).getParentFile(), "rivpts.bin"))))) {
            int n = rin.readInt(); PXs = new float[n]; PZs = new float[n]; PW = new float[n]; PL = new float[n];
            java.util.HashMap<Long, java.util.ArrayList<Integer>> tmp = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) { PXs[i] = rin.readFloat(); PZs[i] = rin.readFloat(); PW[i] = rin.readFloat(); PL[i] = rin.readFloat();
                tmp.computeIfAbsent(hk((int) Math.floor(PXs[i] / HC), (int) Math.floor(PZs[i] / HC)), k -> new java.util.ArrayList<>()).add(i); }
            for (var e : tmp.entrySet()) HASH.put(e.getKey(), e.getValue().stream().mapToInt(Integer::intValue).toArray());
            System.out.println("river points " + n + " in " + HASH.size() + " cells");
        }
        int x0 = skip ? 0 : Integer.parseInt(a[2]), z0 = skip ? 0 : Integer.parseInt(a[3]), nx = skip ? 0 : Integer.parseInt(a[4]), nz = skip ? 0 : Integer.parseInt(a[5]), g = skip ? 0 : Integer.parseInt(a[6]);
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        HolderLookup.Provider P = VanillaRegistries.createLookup();
        var df = P.lookupOrThrow(Registries.DENSITY_FUNCTION);
        Map<String, Role> bind = new java.util.HashMap<>(Map.of("overworld/continents", Role.CONT, "overworld/erosion", Role.ERO, "overworld/ridges", Role.RIDGE, "overworld/offset", Role.OFFSET));
        if (!"0".equals(System.getProperty("noFloat"))) { bind.put("overworld/base_3d_noise", Role.B3D); bind.put("overworld/caves/entrances", Role.ENTR); }
        for (var e : bind.entrySet()) {
            Holder.Reference<DensityFunction> h = df.getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, new ResourceLocation(e.getKey())));
            java.lang.reflect.Field f = Holder.Reference.class.getDeclaredField("value"); f.setAccessible(true);
            f.set(h, rewrap(h.value(), e.getValue()));
        }
        NoiseGeneratorSettings ow = P.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        NoiseRouter r = ow.noiseRouter();
        NoiseRouter r2 = new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                new Guide(Role.TEMP, r.temperature()), new Guide(Role.VEG, r.vegetation()), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), new Guide(Role.FINAL, r.finalDensity()), r.veinToggle(), r.veinRidged(), r.veinGap());
        NoiseGeneratorSettings s2 = new NoiseGeneratorSettings(ow.noiseSettings(), ow.defaultBlock(), ow.defaultFluid(), r2, ow.surfaceRule(), ow.spawnTarget(),
                ow.seaLevel(), ow.disableMobGeneration(), ow.aquifersEnabled(), ow.oreVeinsEnabled(), ow.useLegacyRandomSource());
        RandomState rs = RandomState.create(s2, P.lookupOrThrow(Registries.NOISE), seed);
        BiomeSource bs = MultiNoiseBiomeSource.createFromPreset(P.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        NoiseBasedChunkGenerator gen = new NoiseBasedChunkGenerator(bs, Holder.direct(s2));
        LevelHeightAccessor H = LevelHeightAccessor.create(-64, 384);
        if (a[2].equals("columns")) {                                  // 3D check: overhangs / floating rock and surface water above sea level
            int n = Integer.parseInt(a[3]); OFF = a.length > 4 && a[4].equals("vanilla");
            java.util.Random rnd = new java.util.Random(7);
            float[] bx = {GX0 + 1500, GX0 + GNX * GC - 1500}, bz = {GZ0 + 1500, GZ0 + GNZ * GC - 1500};
            java.util.concurrent.atomic.AtomicIntegerArray bandN = new java.util.concurrent.atomic.AtomicIntegerArray(4), bandO = new java.util.concurrent.atomic.AtomicIntegerArray(4);
            java.util.concurrent.atomic.AtomicInteger expo = new java.util.concurrent.atomic.AtomicInteger(), expoAfter = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicInteger land = new java.util.concurrent.atomic.AtomicInteger(), over = new java.util.concurrent.atomic.AtomicInteger(),
                    floaty = new java.util.concurrent.atomic.AtomicInteger(), pool = new java.util.concurrent.atomic.AtomicInteger(), riverAir = new java.util.concurrent.atomic.AtomicInteger(), riverN = new java.util.concurrent.atomic.AtomicInteger();
            int[][] pts = new int[n][2];
            for (int i = 0; i < n; i++) { pts[i][0] = (int) (bx[0] + rnd.nextDouble() * (bx[1] - bx[0])); pts[i][1] = (int) (bz[0] + rnd.nextDouble() * (bz[1] - bz[0])); }
            java.util.stream.IntStream.range(0, n).parallel().forEach(i -> {
                int x = pts[i][0], z = pts[i][1];
                if (sample(DC, x, z, -5000f) < 50) return;
                NoiseColumn col = gen.getBaseColumn(x, z, H, rs);
                int top = 319; while (top > -64 && col.getBlock(top).isAir()) top--;
                if (top < 63) return;
                land.incrementAndGet();
                if (col.getBlock(top).getFluidState().isSource() && top > 64) pool.incrementAndGet();
                // walk down from the surface: an air run of 4+ (not water) above sea level followed by rock again = overhang
                int y = top, airRun = 0; boolean seen = false;
                while (y > 63) { var b = col.getBlock(y);
                    if (b.isAir()) airRun++; else { if (airRun >= 4) { seen = true; break; } airRun = 0; } y--; }
                if (seen) over.incrementAndGet();
                // exposed: some air run (>=2) under rock above y63 whose top is above a neighbour's surface -> you can see under the rock
                int[] tops = new int[4]; int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int q = 0; q < 4; q++) { NoiseColumn c2 = gen.getBaseColumn(x + nb[q][0], z + nb[q][1], H, rs); int t2 = 319; while (t2 > -64 && c2.getBlock(t2).isAir()) t2--; tops[q] = t2; }
                int minTop = Math.min(Math.min(tops[0], tops[1]), Math.min(tops[2], tops[3]));
                boolean exposed = false; int yy = top - 1, run = 0;
                while (yy > 63) { var bb2 = col.getBlock(yy);
                    if (bb2.isAir()) run++; else { if (run >= 2 && yy + run > minTop) { exposed = true; break; } run = 0; } yy--; }
                // de-floater pass (game side, after the noise stage): short air gaps (<=12) starting within 20 blocks under the surface are filled
                boolean exposedAfter = false; yy = top - 1; run = 0;
                while (yy > 63) { var bb3 = col.getBlock(yy);
                    if (bb3.isAir()) run++; else { if (run >= 2 && yy + run > minTop && !(yy + run >= top - 20 && run <= 12)) { exposedAfter = true; break; } run = 0; } yy--; }
                if (exposedAfter) expoAfter.incrementAndGet();
                if (exposed) { expo.incrementAndGet();
                    StringBuilder sb = new StringBuilder();
                    int y3 = top; char prev = ' '; int start = top;
                    for (; y3 >= Math.max(-64, top - 60); y3--) { var b3 = col.getBlock(y3); char ch = b3.isAir() ? 'A' : b3.getFluidState().isEmpty() ? 'S' : 'W';
                        if (ch != prev) { if (prev != ' ') sb.append(prev).append(start).append('-').append(y3 + 1).append(' '); prev = ch; start = y3; } }
                    sb.append(prev).append(start).append("..");
                    System.out.printf("EXPOSED at %d %d top %d neighbours %d %d %d %d | %s%n", x, z, top, tops[0], tops[1], tops[2], tops[3], sb);
                }
                float[] rr = river(x, z);
                int band = rr != null && rr[0] < rr[1] / 2 + 12 ? 3 : top < 85 ? 0 : top < 130 ? 1 : 2;
                bandN.incrementAndGet(band); if (seen) bandO.incrementAndGet(band);
                if (seen && airRun >= 12) floaty.incrementAndGet();
                float[] rv = river(x, z);
                if (rv != null && rv[0] < rv[1] / 2) { riverN.incrementAndGet(); }
            });
            System.out.printf("COLUMNS %s: land %d, overhang (air 4+ under rock above y63) %.2f%%, big gap 12+ %.2f%%, surface water above y64 %.2f%%%n",
                    OFF ? "vanilla" : "hybrid", land.get(), over.get() * 100.0 / land.get(), floaty.get() * 100.0 / land.get(), pool.get() * 100.0 / land.get());
            System.out.printf("   EXPOSED overhang / floating rock (seen from the side): %.2f%% of land columns (%d); after the de-floater pass: %d%n", expo.get() * 100.0 / land.get(), expo.get(), expoAfter.get());
            String[] nm = {"surface<85", "85-130", ">=130", "next to rivers"};
            for (int b = 0; b < 4; b++) System.out.printf("   %s: %d columns, overhang %.2f%%%n", nm[b], bandN.get(b), bandN.get(b) == 0 ? 0 : bandO.get(b) * 100.0 / bandN.get(b));
            return;
        }
        if (levels) {                                                  // ground under each river cell, rivers not carved
            DataInputStream pin = new DataInputStream(new BufferedInputStream(new FileInputStream(a[3])));
            int n = pin.readInt(); float[] px = new float[n], pz = new float[n];
            for (int i = 0; i < n; i++) { px[i] = pin.readFloat(); pz[i] = pin.readFloat(); }
            short[] out = new short[n];
            java.util.stream.IntStream.range(0, n).parallel().forEach(i -> out[i] = (short) (gen.getBaseHeight((int) px[i], (int) pz[i], Heightmap.Types.OCEAN_FLOOR_WG, H, rs) - 1));
            try (DataOutputStream o = new DataOutputStream(new FileOutputStream(a[4]))) { for (short v : out) o.writeShort(v); }
            System.out.println("levels sampled " + n);
            return;
        }
        short[] hh = new short[nx * nz]; String[] bb = new String[nx * nz];
        long t0 = System.nanoTime();
        ExecutorService ex = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < nx; i++) {
            final int ii = i;
            fs.add(ex.submit(() -> {
                for (int k = 0; k < nz; k++) {
                    int x = x0 + ii * g, z = z0 + k * g;
                    int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, H, rs) - 1;
                    hh[ii * nz + k] = (short) y;
                    bb[ii * nz + k] = bs.getNoiseBiome(x >> 2, Math.max(y, 62) >> 2, z >> 2, rs.sampler()).unwrapKey().map(kk -> kk.location().getPath()).orElse("?");
                }
            }));
        }
        for (Future<?> f : fs) f.get();
        ex.shutdown();
        System.out.printf("sampled %d columns in %.0f s%n", nx * nz, (System.nanoTime() - t0) / 1e9);
        Map<String, Integer> ids = new LinkedHashMap<>();
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(a[7])))) {
            o.writeInt(nx); o.writeInt(nz); o.writeInt(x0); o.writeInt(z0); o.writeInt(g);
            for (short s : hh) o.writeShort(s);
            for (String s : bb) o.writeByte(ids.computeIfAbsent(s, kk -> ids.size()));
            o.writeInt(ids.size());
            for (String s : ids.keySet()) o.writeUTF(s);
        }
    }
}
