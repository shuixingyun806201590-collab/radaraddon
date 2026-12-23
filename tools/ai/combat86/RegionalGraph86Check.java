package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.*;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executors;

/** Run on the mapped Forge 1.20.1 classpath, without Mixin transformation. */
public final class RegionalGraph86Check {
    // Pass every method through a non-chunk visitor for the reference. Its nodes must
    // not be memoized even when the downstream function happens to be NoiseChunk::wrap.
    private record Reference(DensityFunction f) implements DensityFunction {
        public double compute(FunctionContext c) { return f.compute(c); }
        public void fillArray(double[] out, ContextProvider p) { f.fillArray(out,p); }
        public DensityFunction mapAll(Visitor visitor) {
            return new Reference(f.mapAll(new Visitor() {
                public DensityFunction apply(DensityFunction n) { return visitor.apply(n); }
                public NoiseHolder visitNoise(NoiseHolder n) { return visitor.visitNoise(n); }
            }));
        }
        public double maxValue() { return f.maxValue(); }
        public double minValue() { return f.minValue(); }
        public KeyDispatchDataCodec<? extends DensityFunction> codec() { return f.codec(); }
    }

    private static NoiseGeneratorSettings settings(NoiseGeneratorSettings a, boolean reference) {
        NoiseRouter r = a.noiseRouter();
        var fn = (java.util.function.UnaryOperator<DensityFunction>) f -> reference ? new Reference(f) : f;
        var end = reference ? fn.apply(r.finalDensity()) : DensityFunctions.add(r.finalDensity(), DensityFunctions.constant(.035));
        var router = new NoiseRouter(fn.apply(r.barrierNoise()), fn.apply(r.fluidLevelFloodednessNoise()),
                fn.apply(r.fluidLevelSpreadNoise()), fn.apply(r.lavaNoise()), fn.apply(r.temperature()), fn.apply(r.vegetation()),
                fn.apply(r.continents()), fn.apply(r.erosion()), fn.apply(r.depth()), fn.apply(r.ridges()),
                fn.apply(r.initialDensityWithoutJaggedness()), end, fn.apply(r.veinToggle()), fn.apply(r.veinRidged()), fn.apply(r.veinGap()));
        return new NoiseGeneratorSettings(a.noiseSettings(), a.defaultBlock(), a.defaultFluid(), router, a.surfaceRule(),
                a.spawnTarget(), a.seaLevel(), a.disableMobGeneration(), a.isAquifersEnabled(), a.oreVeinsEnabled(), a.useLegacyRandomSource());
    }

    private record Gen(NoiseBasedChunkGenerator generator, RandomState state) {
        void scan(Object[] out, int n, boolean margin) {
            var range = LevelHeightAccessor.create(-64,384);
            int offset = 0;
            for (int i = 0; i < n; i++) {
                int x = margin ? 512 + (i % 48) * 6 : ((i & 1) == 0 ? 0 : 1200) + i % 128;
                int z = -(i * 53 % 256);
                var col = generator.getBaseColumn(x, z, range, state);
                for (int y = -64; y < 320; y++) out[offset++] = col.getBlock(y);
            }
            if (TerrainWorldSnapshot.bound() != null) throw new AssertionError("terrain scope escaped");
        }
    }

    private static long measure(Gen gen, Object[] out) {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().getId();
        long before = bean.getThreadAllocatedBytes(thread);
        gen.scan(out,128,false);
        return bean.getThreadAllocatedBytes(thread) - before;
    }

    private static void equal(Object[] a, Object[] b) {
        for (int i = 0; i < a.length; i++) if (a[i] != b[i])
            throw new AssertionError("column " + (i / 384) + " y " + (i % 384 - 64) + " expected " + a[i] + " got " + b[i]);
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup = VanillaRegistries.createLookup();
        var a = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        var b = settings(a, false);
        var biome = new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
        var noises = lookup.lookupOrThrow(Registries.NOISE);
        for (long seed : new long[]{12345L, -899070L}) {
            Object owner = new Object();
            double[] xs = {-512,512,512,-512}, zs = {512,512,-512,-512};
            var table = ZoneDistanceTable.build(xs,zs,(x,z) -> Math.max(Math.abs(x),Math.abs(z)) - 512);
            float[] flat = new float[4], none = new float[0];
            var guide = new ContinentGuide(seed,xs,zs,-512,-512,2,2,1024,flat,flat,flat,flat,flat,flat,none,none,none,none,new int[0]);
            TerrainWorldSnapshot.begin(owner,seed);
            TerrainWorldSnapshot.publish(owner,seed,table,guide);
            var snapshot = TerrainWorldSnapshot.capture(owner,seed);
            var sampler = new ContinentTransitionSampler(a,b,biome,noises,seed,snapshot);
            var nativeSettings = ContinentWorldOverlay.combine(a,b,sampler);
            var reference = settings(nativeSettings,true);
            var slow = new Gen(new NoiseBasedChunkGenerator(biome, Holder.direct(reference)), RandomState.create(reference,noises,seed));
            var fast = new Gen(new NoiseBasedChunkGenerator(biome, Holder.direct(nativeSettings)), RandomState.create(nativeSettings,noises,seed));
            Object[] expected = new Object[384*128], actual = expected.clone();
            slow.scan(expected,32,false);
            fast.scan(actual,32,false);
            long[] before = new long[3], after = new long[3];
            for (int k = 0; k < before.length; k++) {
                before[k] = measure(slow,expected);
                after[k] = measure(fast,actual);
                equal(expected,actual);
            }
            Arrays.sort(before);
            Arrays.sort(after);
            if (after[1] > before[1] * .65) throw new AssertionError("unreduced graph " + after[1] + " vs " + before[1]);
            System.out.printf("seed=%d columns=128 reference=%d bytes optimized=%d bytes%n",seed,before[1],after[1]);
            slow.scan(expected,48,true);
            var workers = Executors.newFixedThreadPool(2);
            try {
                Object[] other = actual.clone();
                var first = workers.submit(() -> fast.scan(actual,48,true));
                var second = workers.submit(() -> fast.scan(other,48,true));
                first.get(); second.get();
                equal(expected,actual);
                equal(expected,other);
            } finally {
                workers.shutdownNow();
            }
            if (sampler.sampleMisses() == 0) throw new AssertionError("transition not exercised");
            TerrainWorldSnapshot.end(owner);
            try {
                fast.scan(actual,1,false);
                throw new AssertionError("obsolete snapshot reused");
            } catch (CancellationException expectedFailure) {
                if (TerrainWorldSnapshot.bound() != null) throw new AssertionError("stale binding");
            }
        }
        System.out.println("PASS endpoint columns, transition, concurrent workers, epoch invalidation");
    }
}
