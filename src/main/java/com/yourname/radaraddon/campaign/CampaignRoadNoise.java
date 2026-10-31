package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadArea;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * Planner terrain on a detached copy of the vanilla noise generator (same recipe as AmmoVanillaHeightColumn: immutable settings
 * captured on the server thread, generator + RandomState built on the worker that samples). Never touches the live level or a
 * chunk. Only reviewed vanilla noise dimensions qualify (AmmoVanillaHeightCapture.tryCapture); otherwise the road job runs on
 * the server thread in time slices on CampaignRoadLevelTerrain. One probe = one {@code getBaseColumn} scanned for both heights
 * (RD-2: 2.5 ms on vanilla 1.20.1; the RD-1 floor + surface pair was two getBaseHeight columns, 4.5 ms; same results on 1500
 * sampled columns). Top-level class.
 */
final class CampaignRoadNoise implements RoadTerrain {
    private final BiomeSource biomes;
    private final Holder<NoiseGeneratorSettings> settings;
    private final HolderGetter<NormalNoise.NoiseParameters> noises;
    private final long seed;
    private final LevelHeightAccessor height;
    private final RoadArea area;
    private final Thread owner;
    private NoiseBasedChunkGenerator generator;
    private RandomState random;

    private CampaignRoadNoise(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings, HolderGetter<NormalNoise.NoiseParameters> noises, long seed, LevelHeightAccessor height, RoadArea area, Thread owner) {
        this.biomes = biomes; this.settings = settings; this.noises = noises; this.seed = seed; this.height = height; this.area = area; this.owner = owner;
    }

    /** Server thread. null when this level's generator is not reviewed vanilla noise. {@code owner} is the worker allowed to sample. */
    static CampaignRoadNoise capture(ServerLevel l, RoadArea area, Thread owner) {
        if (com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightCapture.tryCapture(l) == null) return null;
        if (!(l.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise)) return null;
        return new CampaignRoadNoise(noise.getBiomeSource(), noise.generatorSettings(), l.registryAccess().lookupOrThrow(Registries.NOISE), l.getSeed(),
                LevelHeightAccessor.create(l.getMinBuildHeight(), l.getHeight()), area, owner);
    }

    private void ensure() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("road noise sampled off its worker");
        if (generator == null) { generator = new NoiseBasedChunkGenerator(biomes, settings); random = RandomState.create(settings.value(), noises, seed); }
    }

    private int sample(int x, int z, Heightmap.Types type) {
        ensure();
        return generator.getBaseHeight(x, z, type, height, random);
    }

    /** {floor, surface} from one noise column: the first block from the top matching each heightmap's predicate, +1 (getBaseHeight's rule). */
    @Override public int[] column(int x, int z) {
        ensure();
        NoiseColumn c = generator.getBaseColumn(x, z, height, random);
        int min = height.getMinBuildHeight(), floor = min, surface = min;
        boolean haveSurface = false;
        for (int y = height.getMaxBuildHeight() - 1; y >= min; y--) {
            BlockState s = c.getBlock(y);
            if (!haveSurface && Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(s)) { surface = y + 1; haveSurface = true; }
            if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(s)) { floor = y + 1; break; }
        }
        return new int[]{floor, surface};
    }

    @Override public int floor(int x, int z) { return sample(x, z, Heightmap.Types.OCEAN_FLOOR_WG); }

    @Override public int surface(int x, int z) { return sample(x, z, Heightmap.Types.WORLD_SURFACE_WG); }

    @Override public boolean blocked(int x, int z) { return area.blocked(x, z); }

    @Override public double[][] nodeObstacles() { return area.nodeObstacles.toArray(new double[0][]); }
}
