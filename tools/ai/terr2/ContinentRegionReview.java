import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;

/** Actual production router/visitor review on the official 1.20.1 runtime; no Forge or user-pack assertion. */
public final class ContinentRegionReview {
    private static int checks, endpointColumns;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    private static NoiseGeneratorSettings finalDensity(NoiseGeneratorSettings s, DensityFunction finalDensity) {
        NoiseRouter r = s.noiseRouter();
        r = new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), finalDensity, r.veinToggle(), r.veinRidged(), r.veinGap());
        return new NoiseGeneratorSettings(s.noiseSettings(), s.defaultBlock(), s.defaultFluid(), r, s.surfaceRule(),
                s.spawnTarget(), s.seaLevel(), s.disableMobGeneration(), s.isAquifersEnabled(),
                s.oreVeinsEnabled(), s.useLegacyRandomSource());
    }

    /** Counter only around a native interpolation input; the generator, visitors, caches and column are genuine MC. */
    private record Counted(DensityFunction argument, AtomicLong calls, TerrainWorldSnapshot snapshot) implements DensityFunction {
        @Override public double compute(FunctionContext c) {
            calls.incrementAndGet();
            check(TerrainWorldSnapshot.bound() == snapshot, "NoiseChunk prefilling escaped its captured snapshot");
            return argument.compute(c);
        }
        @Override public void fillArray(double[] a, ContextProvider p) { p.fillAllDirectly(a, this); }
        @Override public DensityFunction mapAll(Visitor v) { return v.apply(new Counted(argument.mapAll(v), calls, snapshot)); }
        @Override public double minValue() { return argument.minValue(); }
        @Override public double maxValue() { return argument.maxValue(); }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { throw new UnsupportedOperationException("Counter fixture"); }
    }

    private static int runtimeNodes(DensityFunction f, TerrainWorldSnapshot snapshot) {
        int[] count = {0};
        f.mapAll(value -> { if (ContinentRegionDensity.belongsTo(value, snapshot)) count[0]++; return value; });
        return count[0];
    }

    private static void markers(NoiseGeneratorSettings settings, ContinentBench.Gen source,
            ContinentTransitionSampler sampler, int[] inside, int[] outside) {
        AtomicLong a = new AtomicLong(), b = new AtomicLong();
        DensityFunction original = DensityFunctions.interpolated(new Counted(
                DensityFunctions.yClampedGradient(-64, 320, 1, -1), a, sampler.snapshot()));
        DensityFunction continent = DensityFunctions.interpolated(new Counted(
                DensityFunctions.yClampedGradient(-64, 320, 2, -1), b, sampler.snapshot()));
        DensityFunction wrapped = new ContinentRegionDensity(original, continent, sampler, ContinentRegionDensity.Mode.SCALAR);
        DensityFunction once = wrapped.mapAll(f -> f), twice = once.mapAll(f -> f);
        check(runtimeNodes(once, sampler.snapshot()) == 3 && runtimeNodes(twice, sampler.snapshot()) == 3,
                "repeated visitors duplicated or dropped a branch gate");
        NoiseGeneratorSettings test = finalDensity(settings, wrapped);
        RandomState state = RandomState.create(test, ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE), 12345);
        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(source.bs(), Holder.direct(test));
        a.set(0); b.set(0);
        generator.getBaseColumn(outside[0], outside[1], ContinentBench.H, state);
        check(a.get() > 0 && b.get() == 0, "unused continent interpolation was evaluated outside: " + a + "/" + b);
        long outsideCalls = a.get();
        a.set(0); b.set(0);
        generator.getBaseColumn(inside[0], inside[1], ContinentBench.H, state);
        check(a.get() == 0 && b.get() > 0, "unused original interpolation was evaluated inside: " + a + "/" + b);
        check(TerrainWorldSnapshot.bound() == null, "native marker evaluation leaked a snapshot scope");
        System.out.println("MARKER_PREFILL outside_original=" + outsideCalls + " outside_continent=0 inside_original=0 inside_continent=" + b.get());
    }

    private static DensityFunction[] parts(NoiseRouter r) {
        return new DensityFunction[]{r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), r.finalDensity(), r.veinToggle(), r.veinRidged(), r.veinGap()};
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        long seed = 12345;
        ContinentGuide guide;
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[0]))))) {
            guide = ContinentGuide.read(in);
        }
        var shape = CampaignSingleZone.shape(seed);
        double[] xs = shape.xs(), zs = shape.zs();
        ZoneDistanceTable table = ZoneDistanceTable.build(xs, zs, (x, z) -> CampaignSingleZone.signedDistance(xs, zs, x, z));
        ZoneTerrain.set(table); ContinentTerrain.set(guide);
        Object owner = new Object();
        TerrainWorldSnapshot.begin(owner, seed);
        TerrainWorldSnapshot.publish(owner, seed, table, guide);
        TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(owner, seed);
        ContinentBench.Gen original = ContinentBench.gen(seed, false), continent = ContinentBench.gen(seed, true);
        NoiseGeneratorSettings a = original.gen().generatorSettings().value(), b = continent.gen().generatorSettings().value();
        ContinentTransitionSampler sampler = new ContinentTransitionSampler(a, b, original.bs(),
                ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE), seed, snapshot);
        NoiseGeneratorSettings settings = ContinentWorldOverlay.combine(a, b, sampler);
        RandomState state = RandomState.create(settings, ContinentBench.VANILLA.lookupOrThrow(Registries.NOISE), seed);
        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(original.bs(), Holder.direct(settings));
        ZoneTerrain.set(null); ContinentTerrain.set(null); // Only captured inputs may produce the inner terrain now.
        int[] inside = null, outside = null, transition = null;
        for (int edge = 0; edge < xs.length; edge++) {
            int n = (edge + 1) % xs.length;
            double dx = xs[n] - xs[edge], dz = zs[n] - zs[edge], len = Math.hypot(dx, dz);
            double mx = (xs[n] + xs[edge]) * .5, mz = (zs[n] + zs[edge]) * .5, nx = -dz / len, nz = dx / len;
            if (CampaignSingleZone.signedDistance(xs, zs, mx + nx * 128, mz + nz * 128) < 0) { nx = -nx; nz = -nz; }
            if (transition == null) transition = new int[]{(int) Math.round(mx + nx * 128), (int) Math.round(mz + nz * 128)};
            for (double d : new double[]{-256, 63, 240, 241, 272, 512}) {
                int x = (int) Math.round(mx + nx * d), z = (int) Math.round(mz + nz * d);
                double distance = table.distance(x, z);
                if (distance > ContinentRegion.INNER && distance < ContinentRegion.OUTER) continue;
                boolean inner = distance <= ContinentRegion.INNER;
                if (inner && d < 0) inside = new int[]{x, z};
                if (!inner && d > 400) outside = new int[]{x, z};
                ContinentBench.Gen expected = inner ? continent : original;
                var column = generator.getBaseColumn(x, z, ContinentBench.H, state);
                try (var bound = TerrainWorldSnapshot.bind(snapshot)) {
                    var baseline = expected.gen().getBaseColumn(x, z, ContinentBench.H, expected.rs());
                    for (int y = -64; y < 320; y++) check(column.getBlock(y).equals(baseline.getBlock(y)),
                            "endpoint column mismatch d=" + distance + " at " + x + "," + y + "," + z);
                    long directMisses = sampler.sampleMisses();
                    DensityFunction[] before = parts(expected.rs().router()), after = parts(state.router());
                    for (int y : new int[]{-64, 0, 63, 160, 319}) for (int k = 0; k < before.length; k++) {
                        var point = new DensityFunction.SinglePointContext(x, y, z);
                        check(Double.doubleToLongBits(before[k].compute(point)) == Double.doubleToLongBits(after[k].compute(point)),
                                "endpoint router/noise binding mismatch part=" + k + " d=" + distance);
                    }
                    check(sampler.sampleMisses() == directMisses, "direct endpoint density invoked the transition sampler");
                }
                check(TerrainWorldSnapshot.bound() == null, "endpoint column leaked its snapshot scope");
                endpointColumns++;
            }
        }
        // NoiseChunk's cache-all-in-cell can legitimately request nearby transition columns at a boundary endpoint.
        // The complete endpoint column and every directly computed endpoint router entry must still be unchanged.
        System.out.println("ENDPOINT_NEIGHBOUR_SAMPLES native_height_pairs=" + sampler.sampleMisses());
        check(inside != null && outside != null && transition != null, "missing endpoint or transition fixtures");
        markers(a, original, sampler, inside, outside);
        var finalNode = (ContinentRegionDensity) state.router().finalDensity();
        var initialNode = (ContinentRegionDensity) state.router().initialDensityWithoutJaggedness();
        long misses = sampler.sampleMisses();
        int cached = sampler.cacheSize();
        for (int y = -64; y < 320; y++) {
            var point = new DensityFunction.SinglePointContext(transition[0], y, transition[1]);
            double outsideValue = original.rs().router().initialDensityWithoutJaggedness().compute(point);
            double insideValue;
            try (var bound = TerrainWorldSnapshot.bind(snapshot)) {
                insideValue = continent.rs().router().initialDensityWithoutJaggedness().compute(point);
            }
            double expected = outsideValue + (insideValue - outsideValue) * sampler.weightAt(transition[0], transition[1]);
            check(Double.doubleToLongBits(initialNode.compute(point)) == Double.doubleToLongBits(expected),
                    "INITIAL stopped being the cheap original two-branch blend");
        }
        check(sampler.sampleMisses() == misses, "aquifer INITIAL probes triggered native height sampling");
        double last = Double.POSITIVE_INFINITY;
        for (int y = -64; y < 320; y++) {
            double value = finalNode.compute(new DensityFunction.SinglePointContext(transition[0], y, transition[1]));
            check(value <= last, "FINAL height profile was not monotone");
            last = value;
        }
        check(sampler.sampleMisses() == misses + 1 && sampler.cacheSize() == cached + 1,
                "one FINAL transition column sampled more than once");
        check(ContinentRegionDensity.belongsTo(finalNode, snapshot), "matching worker review refused the regional node");
        java.lang.ref.Reference.reachabilityFence(owner);
        Object replacement = new Object();
        TerrainWorldSnapshot.begin(replacement, seed);
        boolean rejected = false;
        try { sampler.height(transition[0], transition[1]); } catch (CancellationException expected) { rejected = true; }
        check(rejected, "obsolete sampler reused a cached height");
        rejected = false;
        try { finalNode.compute(new DensityFunction.SinglePointContext(outside[0], 63, outside[1])); }
        catch (CancellationException expected) { rejected = true; }
        check(rejected && !ContinentRegionDensity.belongsTo(finalNode, snapshot), "obsolete outer endpoint escaped epoch validation");
        check(TerrainWorldSnapshot.bound() == null, "cancelled sampler leaked a snapshot scope");
        System.out.println("REGION_REVIEW PASS checks=" + checks + " native_endpoint_columns=" + endpointColumns
                + " router_parts=15 final_height_pair=1 initial_height_pairs=0; actual production classes/native MC; no Forge or user-pack claim");
    }
}
