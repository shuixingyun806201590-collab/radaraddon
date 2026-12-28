package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadArea;
import com.yourname.radaraddon.campaign.road.RoadTerrain;
import com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightColumn;
import com.yourname.radaraddon.worldgen.continent.ContinentSurface;
import com.yourname.radaraddon.worldgen.continent.ContinentNativeColumns;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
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
 * chunk. Reviewed vanilla noise and the matching campaign terrain snapshot qualify (AmmoVanillaHeightCapture.tryCapture);
 * otherwise the planner requests one column at a time through RoadColumnGate.
 * Fine grids reuse native interpolation/aquifer buffers within a 16-block tile. Sparse grids without a regional overlay,
 * or deep inside its continent, use one interpolation cell matching vanilla's horizontal construction extent.
 * Regional edge/outside and unspecified grids retain the original full-column path.
 * Sampling coordinates, height predicates and river-water corrections remain unchanged.
 */
final class CampaignRoadNoise implements RoadTerrain {
    private final BiomeSource biomes;
    private final Holder<NoiseGeneratorSettings> settings;
    private final HolderGetter<NormalNoise.NoiseParameters> noises;
    private final long seed;
    private final LevelHeightAccessor height;
    private final RoadArea area;
    private final Thread owner;
    private final TerrainWorldSnapshot terrain;
    private ContinentNativeColumns columns;
    private ContinentNativeColumns sparseColumns;
    private NoiseBasedChunkGenerator generator;
    private RandomState random;
    // Only transferred after the previous worker's volatile done publication, never shared live.
    private com.yourname.radaraddon.campaign.road.RoadColumnMemo memo;
    private volatile int reused;

    TerrainWorldSnapshot snapshot() { return terrain; }
    int reused() { return reused; }
    void reuse(com.yourname.radaraddon.campaign.road.RoadColumnMemo prior) {
        memo = prior == null ? new com.yourname.radaraddon.campaign.road.RoadColumnMemo() : prior;
    }
    com.yourname.radaraddon.campaign.road.RoadColumnMemo completedMemo() { return memo; }

    private CampaignRoadNoise(BiomeSource biomes, Holder<NoiseGeneratorSettings> settings, HolderGetter<NormalNoise.NoiseParameters> noises, long seed, LevelHeightAccessor height, RoadArea area, Thread owner, TerrainWorldSnapshot terrain) {
        this.biomes = biomes; this.settings = settings; this.noises = noises; this.seed = seed; this.height = height; this.area = area; this.owner = owner; this.terrain = terrain;
    }

    /** Server thread. null for an unreviewed generator. {@code owner} is the worker allowed to sample. */
    static CampaignRoadNoise capture(ServerLevel l, RoadArea area, Thread owner) {
        var captured = com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightCapture.tryCapture(l);
        TerrainWorldSnapshot snapshot;
        if (captured != null && captured.column() instanceof AmmoVanillaHeightColumn column)
            snapshot = column.terrainSnapshot();
        else {
            snapshot = com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightCapture.reviewedRoadRecipe(l);
            if (snapshot == null) return null;
        }
        if (!(l.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator noise)) return null;
        return new CampaignRoadNoise(noise.getBiomeSource(), noise.generatorSettings(), l.registryAccess().lookupOrThrow(Registries.NOISE), l.getSeed(),
                LevelHeightAccessor.create(l.getMinBuildHeight(), l.getHeight()), area, owner, snapshot);
    }

    private void ensure() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("road noise sampled off its worker");
        if (generator == null) { generator = new NoiseBasedChunkGenerator(biomes, settings); random = RandomState.create(settings.value(), noises, seed); }
    }

    private int sample(int x, int z, Heightmap.Types type) {
        requireCurrent();
        try (TerrainWorldScope scope = terrain == null ? null : TerrainWorldSnapshot.bind(terrain)) {
            ensure();
            int result = generator.getBaseHeight(x, z, type, height, random);
            if (type == Heightmap.Types.WORLD_SURFACE_WG) result = riverSurface(x, z, result);
            requireCurrent();
            return result;
        }
    }

    private void requireCurrent() {
        if (terrain != null && !terrain.isCurrent()) throw new IllegalStateException("road terrain world has closed or changed");
    }

    private int riverSurface(int x, int z, int value) {
        if (terrain == null || terrain.table() == null
                || terrain.table().distance(x, z) > com.yourname.radaraddon.worldgen.continent.ContinentRegion.INNER) return value;
        return ContinentSurface.height(terrain.guide(), x, z, value);
    }

    /** {floor, surface}: the first block from the top matching each heightmap's predicate, +1 (getBaseHeight's rule). */
    @Override public int[] column(int x, int z) {
        requireCurrent();
        try (TerrainWorldScope scope = terrain == null ? null : TerrainWorldSnapshot.bind(terrain)) {
            ensure();
            NoiseColumn c = generator.getBaseColumn(x, z, height, random);
            int min = height.getMinBuildHeight(), floor = min, surface = min;
            boolean haveSurface = false;
            for (int y = height.getMaxBuildHeight() - 1; y >= min; y--) {
                BlockState s = c.getBlock(y);
                if (!haveSurface && Heightmap.Types.WORLD_SURFACE_WG.isOpaque().test(s)) { surface = y + 1; haveSurface = true; }
                if (Heightmap.Types.OCEAN_FLOOR_WG.isOpaque().test(s)) { floor = y + 1; break; }
            }
            surface = riverSurface(x, z, surface);
            requireCurrent();
            return new int[]{floor, surface};
        }
    }

    @Override public int[] column(int x, int z, int spacing) {
        if (spacing <= 0 || memo == null) return sampleColumn(x, z, spacing);
        requireCurrent();
        if (Thread.currentThread() != owner) throw new IllegalStateException("road memo sampled off its worker");
        long key = ((long)x << 32) ^ (z & 0xffffffffL);
        int[] found = memo.get(key);
        if (found != null) { reused++; return found; }
        int[] v = sampleColumn(x, z, spacing);
        if (memo.size() < 131072) memo.put(key, v[0], v[1]);
        return v;
    }

    private int[] sampleColumn(int x, int z, int spacing) {
        if (spacing <= 0) return column(x, z);
        requireCurrent();
        if (spacing >= 16 && !sparseColumnAllowed(x, z)) return column(x, z);
        try (TerrainWorldScope scope = terrain == null ? null : TerrainWorldSnapshot.bind(terrain)) {
            ensure();
            ContinentNativeColumns sampler;
            if (spacing >= 16) {
                if (sparseColumns == null) sparseColumns = ContinentNativeColumns.singleCell(settings.value(), random, height);
                sampler = sparseColumns;
            } else {
                if (columns == null) columns = new ContinentNativeColumns(settings.value(), random, height, false);
                sampler = columns;
            }
            int floor = sampler.floorHeight(x, z), surface = sampler.surfaceHeight(x, z);
            // The previous paired scan ended at the first solid block. A custom air-but-solid block may
            // stop that scan before any WORLD_SURFACE match; keep its original missing-surface result.
            if (surface < floor) surface = height.getMinBuildHeight();
            surface = riverSurface(x, z, surface);
            requireCurrent();
            return new int[]{floor, surface};
        }
    }

    private boolean sparseColumnAllowed(int x, int z) {
        if (terrain == null || terrain.table() == null) return true;
        // Only flagged interior blocks are proved wholly >512 blocks from the polygon border.
        // The regional transition did not show a repeatable speedup, so keep its original
        // full-column path, plus all unmeasured edge/outside blocks. No live-world lookup.
        var table = terrain.table();
        return table.flagged(x, z) && table.distance(x, z) < 0.0;
    }

    @Override public int floor(int x, int z) { return sample(x, z, Heightmap.Types.OCEAN_FLOOR_WG); }

    @Override public int surface(int x, int z) { return sample(x, z, Heightmap.Types.WORLD_SURFACE_WG); }

    @Override public boolean blocked(int x, int z) { return area.blocked(x, z); }

    @Override public double[][] nodeObstacles() { return area.nodeObstacles.toArray(new double[0][]); }
}
