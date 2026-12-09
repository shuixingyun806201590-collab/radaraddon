import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Design experiment, not a production-wrapper test. All input noise functions, interpolation, aquifers,
 * getBaseColumn/getBaseHeight and TERR2 shaping are actual Minecraft/production implementations.
 * Outer references are official overworld/amplified: neither is represented as the missing user's islands pack.
 */
public final class TransitionExperiment {
    static final long SEED = 12345;
    static final LevelHeightAccessor HEIGHT = LevelHeightAccessor.create(-64, 384);
    static ZoneDistanceTable table;
    static double[] xs, zs;
    static long nativeColumns;
    static boolean heightPrototype;

    record Gen(String name, NoiseBasedChunkGenerator generator, RandomState state) {
        int top(int x, int z) { return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, HEIGHT, state) - 1; }
        NoiseColumn column(int x, int z) { nativeColumns++; return generator.getBaseColumn(x, z, HEIGHT, state); }
    }

    /** Proposed spatial weight; isolated here to test the design before its implementation is installed. */
    static double innerWeight(int x, int z) {
        double d = table.distance(x, z);
        if (d <= 64.0) return 1.0;
        if (d >= 240.0) return 0.0;
        double q = (240.0 - d) / 176.0;
        return q * q * (3.0 - 2.0 * q);
    }

    record CandidateBlend(DensityFunction outer, DensityFunction inner) implements DensityFunction {
        @Override public double compute(FunctionContext c) {
            double w = innerWeight(c.blockX(), c.blockZ());
            if (w <= 0) return outer.compute(c);
            if (w >= 1) return inner.compute(c);
            double a = outer.compute(c);
            return a + (inner.compute(c) - a) * w;
        }
        @Override public void fillArray(double[] a, ContextProvider p) { p.fillAllDirectly(a, this); }
        @Override public DensityFunction mapAll(Visitor v) { return v.apply(new CandidateBlend(outer.mapAll(v), inner.mapAll(v))); }
        @Override public double minValue() { return Math.min(outer.minValue(), inner.minValue()); }
        @Override public double maxValue() { return Math.max(outer.maxValue(), inner.maxValue()); }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { throw new UnsupportedOperationException("Experiment has no registry/serialization claim"); }
    }

    static DensityFunction blend(DensityFunction outer, DensityFunction inner) { return new CandidateBlend(outer, inner); }

    /** Bounded experiment-only cache. Samples separate native generators, never scans a wrapped interpolator. */
    static final class HeightSamples {
        final Gen outer, inner;
        long misses;
        final LinkedHashMap<Long, int[]> cache = new LinkedHashMap<>(128, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long,int[]> entry) { return size() > 2048; }
        };
        HeightSamples(Gen outer, Gen inner) { this.outer=outer; this.inner=inner; }
        synchronized int[] at(int x,int z) {
            long key=((long)x<<32) | (z & 0xffffffffL);
            int[] heights=cache.get(key);
            if (heights == null) { misses++; heights=new int[]{outer.top(x,z),inner.top(x,z)}; cache.put(key,heights); }
            return heights;
        }
    }

    /** Minimal monotone surface prototype only within the blend band; not a proposed unreviewed production class. */
    record HeightPrototype(DensityFunction outer, DensityFunction inner, HeightSamples samples) implements DensityFunction {
        @Override public double compute(FunctionContext c) {
            double w=innerWeight(c.blockX(),c.blockZ());
            if (w<=0) return outer.compute(c);
            if (w>=1) return inner.compute(c);
            int[] h=samples.at(c.blockX(),c.blockZ());
            double surface=h[0]+(h[1]-h[0])*w;
            return Math.max(-1,Math.min(1,(surface+0.5-c.blockY())*0.125));
        }
        @Override public void fillArray(double[] a,ContextProvider p) { p.fillAllDirectly(a,this); }
        @Override public DensityFunction mapAll(Visitor v) { return v.apply(new HeightPrototype(outer.mapAll(v),inner.mapAll(v),samples)); }
        @Override public double minValue() { return Math.min(-1,Math.min(outer.minValue(),inner.minValue())); }
        @Override public double maxValue() { return Math.max(1,Math.max(outer.maxValue(),inner.maxValue())); }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { throw new UnsupportedOperationException("Experiment only"); }
    }

    static Gen make(String name, NoiseGeneratorSettings settings, HolderLookup.Provider provider) {
        RandomState state = RandomState.create(settings, provider.lookupOrThrow(Registries.NOISE), SEED);
        BiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(provider.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        return new Gen(name, new NoiseBasedChunkGenerator(biomes, Holder.direct(settings)), state);
    }

    static NoiseGeneratorSettings copy(NoiseGeneratorSettings s, NoiseRouter r) {
        return new NoiseGeneratorSettings(s.noiseSettings(), s.defaultBlock(), s.defaultFluid(), r, s.surfaceRule(), s.spawnTarget(),
                s.seaLevel(), s.disableMobGeneration(), s.aquifersEnabled(), s.oreVeinsEnabled(), s.useLegacyRandomSource());
    }

    static NoiseRouter combined(NoiseRouter o, NoiseRouter i, HeightSamples samples) {
        return new NoiseRouter(o.barrierNoise(), o.fluidLevelFloodednessNoise(), o.fluidLevelSpreadNoise(), o.lavaNoise(),
                blend(o.temperature(), i.temperature()), blend(o.vegetation(), i.vegetation()), blend(o.continents(), i.continents()),
                blend(o.erosion(), i.erosion()), blend(o.depth(), i.depth()), blend(o.ridges(), i.ridges()),
                blend(o.initialDensityWithoutJaggedness(), i.initialDensityWithoutJaggedness()),
                heightPrototype ? new HeightPrototype(o.finalDensity(),i.finalDensity(),samples) : blend(o.finalDensity(), i.finalDensity()),
                o.veinToggle(), o.veinRidged(), o.veinGap());
    }

    record Cap(int top, int bottom, int airBottom, int airTop, int neighbourMinTop) {
        int gap() { return airTop - airBottom + 1; }
    }

    static int solidTop(NoiseColumn c) {
        for (int y = 319; y >= -64; y--) if (solid(c.getBlock(y))) return y;
        return -65;
    }

    static boolean solid(BlockState s) { return !s.isAir() && s.getFluidState().isEmpty(); }

    /** A visible top cap: air gap above sea and above at least one adjacent column's top, not an underground cave. */
    static Cap cap(Gen g, int x, int z, NoiseColumn c) {
        int top = solidTop(c);
        if (top <= 66) return null;
        int y = top;
        while (y > 63 && solid(c.getBlock(y))) y--;
        int capBottom = y + 1, airTop = y;
        while (y > 63 && c.getBlock(y).isAir()) y--;
        if (airTop - y < 2) return null;
        int min = Math.min(Math.min(g.top(x + 1, z), g.top(x - 1, z)), Math.min(g.top(x, z + 1), g.top(x, z - 1)));
        return airTop > min ? new Cap(top, capBottom, y + 1, airTop, min) : null;
    }

    static List<int[]> samples() {
        ArrayList<int[]> points = new ArrayList<>();
        for (int e = 0; e < xs.length; e++) {
            int next = (e + 1) % xs.length;
            double dx = xs[next] - xs[e], dz = zs[next] - zs[e], length = Math.hypot(dx, dz);
            double nx = -dz / length, nz = dx / length;
            double mx = (xs[e] + xs[next]) / 2, mz = (zs[e] + zs[next]) / 2;
            if (CampaignSingleZone.signedDistance(xs, zs, mx + nx * 128, mz + nz * 128) < 0) { nx = -nx; nz = -nz; }
            for (double along = 128; along < length - 128; along += 256) {
                double bx = xs[e] + dx * along / length, bz = zs[e] + dz * along / length;
                for (int d = 80; d <= 224; d += 16) {
                    int x = (int)Math.round(bx + nx * d), z = (int)Math.round(bz + nz * d);
                    if (table.distance(x, z) > 64 && table.distance(x, z) < 240) points.add(new int[]{x, z});
                }
            }
        }
        return points;
    }

    static void saveWindow(Gen outer, Gen inner, Gen mixed, int x, int z, Path out, String name) throws IOException {
        try (PrintWriter p = new PrintWriter(Files.newBufferedWriter(out.resolve(name + ".tsv")))) {
            p.println("x\tz\ty\tdistance\tinner_weight\touter\tinner\tmixed");
            for (int xx = x - 12; xx <= x + 12; xx++) {
                NoiseColumn a = outer.column(xx, z), b = inner.column(xx, z), c = mixed.column(xx, z);
                for (int y = 40; y <= Math.max(Math.max(solidTop(a), solidTop(b)), solidTop(c)) + 3; y++)
                    p.printf(Locale.ROOT, "%d\t%d\t%d\t%.8f\t%.8f\t%s\t%s\t%s%n", xx, z, y, table.distance(xx,z), innerWeight(xx,z),
                            block(a.getBlock(y)), block(b.getBlock(y)), block(c.getBlock(y)));
            }
        }
    }

    static String block(BlockState b) { return b.isAir() ? "air" : b.getFluidState().isEmpty() ? "solid" : "fluid"; }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        heightPrototype=args[0].equals("height");
        var shape = CampaignSingleZone.shape(SEED);
        xs = shape.xs(); zs = shape.zs();
        table = ZoneDistanceTable.build(xs, zs, (x,z) -> CampaignSingleZone.signedDistance(xs,zs,x,z));
        ZoneTerrain.set(table);
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[1]))))) {
            ContinentGuide guide = ContinentGuide.read(in);
            if (guide == null || !guide.matches(SEED, xs, zs)) throw new IllegalStateException("Guide mismatch");
            ContinentTerrain.set(guide);
        }
        ContinentBench.Gen existing = ContinentBench.gen(SEED, true);
        Gen inner = new Gen("existing-TERR2-v2", existing.gen(), existing.rs());
        NoiseGeneratorSettings inside = existing.gen().generatorSettings().value();
        List<int[]> points = samples();
        System.out.printf("EXPERIMENT seed=%d samplePoints=%d actualTERR2=true actualNativeColumns=true proposedBlend=64..240 heightPrototype=%s userIslandsPack=false%n", SEED, points.size(),heightPrototype);
        Path out = Path.of(args[2]);
        int totalWitnesses = 0;
        for (ResourceKey<NoiseGeneratorSettings> preset : List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.AMPLIFIED)) {
            HolderLookup.Provider p = VanillaRegistries.createLookup();
            NoiseGeneratorSettings s = p.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(preset).value();
            Gen outer = make(preset.location().getPath(), s, p);
            HeightSamples heightSamples=new HeightSamples(outer,inner);
            Gen mixed = make(outer.name + "+TERR2", copy(s, combined(s.noiseRouter(), inside.noiseRouter(),heightSamples)), p);
            if (heightPrototype) {
                int[][] witnesses=outer.name.equals("overworld") ? new int[][]{{-33175,3825},{-32781,2761}} : new int[][]{{-32213,11177},{-31519,2545}};
                int caps=0,maxExtra=0,checked=0;
                for (int[] witness:witnesses) {
                    for (int dx=-8;dx<=8;dx++) for (int dz=-8;dz<=8;dz++) {
                        int x=witness[0]+dx,z=witness[1]+dz;
                        NoiseColumn c=mixed.column(x,z);
                        checked++;
                        if (cap(mixed,x,z,c)!=null) caps++;
                        int mh=solidTop(c),oh=outer.top(x,z),ih=inner.top(x,z);
                        for (int[] offset:new int[][]{{1,0},{0,1}}) {
                            int xx=x+offset[0],zz=z+offset[1];
                            int extra=Math.abs(mixed.top(xx,zz)-mh)-Math.max(Math.abs(outer.top(xx,zz)-oh),Math.abs(inner.top(xx,zz)-ih));
                            maxExtra=Math.max(maxExtra,extra);
                        }
                    }
                    int x=witness[0],z=witness[1];
                    System.out.printf(Locale.ROOT,"HEIGHT_WITNESS outer=%s x=%d z=%d outerTop=%d innerTop=%d newTop=%d exposed=%s%n",outer.name,x,z,outer.top(x,z),inner.top(x,z),mixed.top(x,z),cap(mixed,x,z,mixed.column(x,z)));
                    saveWindow(outer,inner,mixed,x,z,out,outer.name+"-height-"+x+"-"+z);
                }
                System.out.printf("HEIGHT_RESULT outer=%s checked=%d exposedTopCaps=%d maxAddedNeighbourStep=%d branchHeightCacheMisses=%d%n",outer.name,checked,caps,maxExtra,heightSamples.misses);
                if (caps>0 || maxExtra>8) throw new AssertionError("Height prototype did not remove the local counterexample");
                continue;
            }
            int checked=0, landSea=0, newCaps=0, maxExtra=0, witnesses=0;
            for (int[] point : points) {
                int x=point[0], z=point[1];
                checked++;
                int oh=outer.top(x,z), ih=inner.top(x,z);
                if (oh < 80 || ih >= 63 || oh - ih < 24) continue;
                landSea++;
                NoiseColumn mc=mixed.column(x,z);
                Cap c=cap(mixed,x,z,mc);
                if (c != null) {
                    Cap oc=cap(outer,x,z,outer.column(x,z)), ic=cap(inner,x,z,inner.column(x,z));
                    if (oc == null && ic == null) {
                        newCaps++; totalWitnesses++;
                        System.out.printf(Locale.ROOT,"NEW_EXPOSED_CAP outer=%s x=%d z=%d d=%.6f w=%.6f heights=%d/%d/%d cap=%s inputsHaveVisibleCap=false%n",
                                outer.name,x,z,table.distance(x,z),innerWeight(x,z),oh,ih,solidTop(mc),c);
                        if (witnesses++ < 2) saveWindow(outer,inner,mixed,x,z,out,outer.name+"-cap-"+witnesses);
                    }
                }
                int mh=solidTop(mc);
                for (int[] n : new int[][]{{1,0},{0,1}}) {
                    int xx=x+n[0], zz=z+n[1];
                    int o2=outer.top(xx,zz), i2=inner.top(xx,zz), m2=mixed.top(xx,zz);
                    int natural=Math.max(Math.abs(o2-oh),Math.abs(i2-ih));
                    int extra=Math.abs(m2-mh)-natural;
                    if (extra > maxExtra) {
                        maxExtra=extra;
                        if (extra>8) System.out.printf(Locale.ROOT,"EXTRA_STEP outer=%s from=%d,%d to=%d,%d d=%.6f outer=%d/%d inner=%d/%d mixed=%d/%d extra=%d%n",
                                outer.name,x,z,xx,zz,table.distance(x,z),oh,o2,ih,i2,mh,m2,extra);
                    }
                }
                if (newCaps>=2 && maxExtra>8) break;
            }
            System.out.printf("RESULT outer=%s examined=%d landSeaColumns=%d newVisibleCaps=%d maxAddedNeighbourStep=%d nativeColumns=%d%n",outer.name,checked,landSea,newCaps,maxExtra,nativeColumns);
        }
        System.out.println("EXPERIMENT_FINISHED explicitWitnesses="+totalWitnesses+"; not an assertion of production/Forge/user-pack correctness");
    }
}
