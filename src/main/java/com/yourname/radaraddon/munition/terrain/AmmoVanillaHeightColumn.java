package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detached vanilla column: immutable settings plus bounded native noise buffers per worker.
 * It holds no Level and never calls the live world's generator or requests a chunk.
 */
public final class AmmoVanillaHeightColumn implements AmmoHeightColumn {
    private final BiomeSource biomes;
    private final Holder<NoiseGeneratorSettings> settings;
    private final HolderGetter<NormalNoise.NoiseParameters> noises;
    private final long seed;
    private final ConcurrentHashMap<Thread, AmmoVanillaHeightSampler> samplers = new ConcurrentHashMap<>();
    private final LevelHeightAccessor height;
    private final TerrainWorldSnapshot terrain;

    public AmmoVanillaHeightColumn(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings,
                                   HolderGetter<NormalNoise.NoiseParameters> noises, long seed, LevelHeightAccessor height) {
        this(biomes, settings, noises, seed, height, null);
    }

    public AmmoVanillaHeightColumn(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings,
                                   HolderGetter<NormalNoise.NoiseParameters> noises, long seed, LevelHeightAccessor height,
                                   TerrainWorldSnapshot terrain) {
        this.biomes = biomes; this.settings = settings; this.noises = noises; this.seed = seed;
        this.height = height;
        this.terrain = terrain;
    }

    /** The same immutable terrain inputs approved by the main-thread router gate; null for plain vanilla density. */
    public TerrainWorldSnapshot terrainSnapshot() { return terrain; }

    @Override
    public int sample(int blockX, int blockZ) {
        if (settings == null || noises == null || height == null) return Integer.MIN_VALUE;
        if (!Thread.currentThread().getName().startsWith("radaraddon-base-height-")) return Integer.MIN_VALUE;
        if (Math.abs((long) blockX) > 30_000_000L || Math.abs((long) blockZ) > 30_000_000L) {
            return Integer.MIN_VALUE;
        }
        if (terrain != null && !terrain.isCurrent()) return Integer.MIN_VALUE;
        try (TerrainWorldScope ignored = terrain == null ? null : TerrainWorldSnapshot.bind(terrain)) {
            AmmoVanillaHeightSampler sampler = samplers.computeIfAbsent(Thread.currentThread(),
                    unused -> new AmmoVanillaHeightSampler(settings, noises, seed, height));
            // Match native projectile block collision: water is traversable, the seabed is not.
            // The 9 x 9 projectile grid used to rebuild the density graph 81 times per chunk.
            // Reuse the native interpolation/aquifer buffers without reducing the sampled grid.
            int result = sampler.columns.floorHeight(blockX, blockZ);
            return terrain == null || terrain.isCurrent() ? result : Integer.MIN_VALUE;
        } catch (Throwable ignored) {
            return Integer.MIN_VALUE;
        }
    }
}

