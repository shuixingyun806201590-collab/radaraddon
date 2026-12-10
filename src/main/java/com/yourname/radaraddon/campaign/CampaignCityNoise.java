package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.munition.terrain.AmmoVanillaHeightCapture;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.worldgen.continent.ContinentNativeColumns;
import com.yourname.radaraddon.worldgen.continent.ContinentRegion;
import com.yourname.radaraddon.worldgen.continent.ContinentSurface;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.concurrent.ConcurrentHashMap;

/** Captured city-search inputs; workers never read the live level or request a chunk. */
final class CampaignCityNoise {
    private final NoiseGeneratorSettings settings;
    private final HolderGetter<NormalNoise.NoiseParameters> noises;
    private final long seed;
    private final LevelHeightAccessor height;
    private final TerrainWorldSnapshot terrain;
    private final boolean rivers;
    private final ConcurrentHashMap<Thread, ContinentNativeColumns> columns = new ConcurrentHashMap<>();

    private CampaignCityNoise(NoiseGeneratorSettings settings, HolderGetter<NormalNoise.NoiseParameters> noises,
                              long seed, LevelHeightAccessor height, TerrainWorldSnapshot terrain, boolean rivers) {
        this.settings = settings; this.noises = noises; this.seed = seed; this.height = height;
        this.terrain = terrain; this.rivers = rivers;
    }

    /** Main-thread capture only. Unreviewed recipes keep CampaignTerrain.genRaw's existing path. */
    static CampaignCityNoise capture(ServerLevel level) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread()) return null;
        if (AmmoVanillaHeightCapture.tryCapture(level) == null) return null;
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator generator)) return null;
        TerrainWorldSnapshot terrain = TerrainWorldSnapshot.capture(level.getServer(), level.getSeed());
        boolean rivers = level.dimension() == Level.OVERWORLD;
        if (rivers && terrain == null) return null;
        return new CampaignCityNoise(generator.generatorSettings().value(), level.registryAccess().lookupOrThrow(Registries.NOISE),
                level.getSeed(), LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight()), terrain, rivers);
    }

    int height(int x, int z, Heightmap.Types type) {
        if (type != Heightmap.Types.OCEAN_FLOOR_WG && type != Heightmap.Types.WORLD_SURFACE_WG)
            throw new IllegalArgumentException("Unsupported city heightmap: " + type);
        requireCurrent();
        try (TerrainWorldScope ignored = terrain == null ? null : TerrainWorldSnapshot.bind(terrain)) {
            ContinentNativeColumns sampler = columns.computeIfAbsent(Thread.currentThread(), thread ->
                    new ContinentNativeColumns(settings, RandomState.create(settings, noises, seed), height, false));
            int value = type == Heightmap.Types.WORLD_SURFACE_WG ? sampler.surfaceHeight(x, z) : sampler.floorHeight(x, z);
            // Match CampaignTerrain.genRaw: river water belongs only to the captured overworld inputs.
            if (type == Heightmap.Types.WORLD_SURFACE_WG && rivers && terrain != null && terrain.table() != null
                    && terrain.table().distance(x, z) <= ContinentRegion.INNER)
                value = ContinentSurface.height(terrain.guide(), x, z, value);
            requireCurrent();
            return value;
        }
    }

    private void requireCurrent() {
        if (terrain != null && !terrain.isCurrent()) throw new IllegalStateException("city terrain world has closed or changed");
    }
}
