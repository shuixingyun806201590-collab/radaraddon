package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;

/** Real MC noise sampling; no game, Integrated API mixin launch or world writes. */
public final class ContinentStructureChecks {
    static int checks;
    static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup = VanillaRegistries.createLookup();
        var biomes = new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));
        for (var key : List.of(NoiseGeneratorSettings.OVERWORLD, NoiseGeneratorSettings.AMPLIFIED)) {
            var settings = lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();
            var state = RandomState.create(settings, lookup.lookupOrThrow(Registries.NOISE), 12345L);
            var range = settings.noiseSettings();
            var height = LevelHeightAccessor.create(range.minY(), range.height());
            var noise = new ContinentNoiseChunk(4, state, 0, 0, range, settings,
                    (x,y,z) -> new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid()));
            Field structureField = Arrays.stream(NoiseChunk.class.getDeclaredFields())
                    .filter(f -> f.getType() == DensityFunctions.BeardifierOrMarker.class).findFirst().orElseThrow();
            structureField.setAccessible(true);
            Object structure = structureField.get(noise);
            // Old production code fails here: its real Beardifier is intercepted by Integrated API.
            check(!(structure instanceof Beardifier), "detached sampler must not instantiate a live structure Beardifier");
            var zero = (DensityFunctions.BeardifierOrMarker) structure;
            check(zero.compute(new DensityFunction.SinglePointContext(4096, 64, 6336)) == 0,
                    "no structure contribution at reported chunk area");
            double[] values = {1, Double.NaN, -5};
            zero.fillArray(values, null);
            check(Arrays.equals(values, new double[3]), "batch evaluation clears every value without context access");
            check(zero.minValue() == 0 && zero.maxValue() == 0, "zero bounds");
            var generator = new NoiseBasedChunkGenerator(biomes, Holder.direct(settings));
            var columns = new ContinentNativeColumns(settings, state, height);
            int[][] points = {{0,0},{15,15},{1,1},{8,4},{-1,-1},{-16,-16},{-17,15},
                    {4096,6336},{4159,6321},{4144,6320},{-33175,3825},{-32781,2761}};
            int[] expected = new int[points.length];
            for (int i = 0; i < points.length; i++) {
                int x = points[i][0], z = points[i][1];
                expected[i] = generator.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,height,state) - 1;
                check(columns.top(x,z) == expected[i], "native height equals vanilla " + key + " at " + x + "," + z);
            }
            var executor = Executors.newFixedThreadPool(4);
            try {
                List<Future<Boolean>> jobs = new ArrayList<>();
                for (int worker = 0; worker < 4; worker++) jobs.add(executor.submit(() -> {
                    for (int round = 0; round < 3; round++) for (int i = points.length - 1; i >= 0; i--)
                        if (columns.top(points[i][0], points[i][1]) != expected[i]) return false;
                    return true;
                }));
                for (var job : jobs) check(job.get(45, TimeUnit.SECONDS), "concurrent native columns remain exact");
            } finally { executor.shutdownNow(); }
        }
        System.out.println("CONTINENT STRUCTURE CHECKS PASS: " + checks);
    }
}
