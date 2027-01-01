package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/** Capture the recipe on the server. Construct and reuse the private noise graph on the sole worker. */
final class CannonHeightSource implements CannonFarSurface.Heights {
    private final TerrainWorldSnapshot terrain;
    private final Supplier<CannonFarSurface.Heights> factory;
    private CannonFarSurface.Heights sampler;

    static CannonFarSurface.Heights capture(ServerLevel level) {
        var height = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
        var generator = level.getChunkSource().getGenerator();
        if (!(generator instanceof NoiseBasedChunkGenerator noise)) {
            var state = level.getChunkSource().randomState();
            return (x,z) -> generator.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,height,state);
        }
        var biomes = noise.getBiomeSource();
        var settings = noise.generatorSettings();
        var noises = level.registryAccess().lookupOrThrow(Registries.NOISE);
        long seed = level.getSeed();
        var snapshot = level.dimension() == Level.OVERWORLD ? TerrainWorldSnapshot.capture(level.getServer(),seed) : null;
        return new CannonHeightSource(snapshot, () -> {
            var detached = new NoiseBasedChunkGenerator(biomes, settings);
            var state = RandomState.create(settings.value(), noises, seed);
            return (x,z) -> detached.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,height,state);
        });
    }

    private CannonHeightSource(TerrainWorldSnapshot terrain, Supplier<CannonFarSurface.Heights> factory) {
        this.terrain = terrain;
        this.factory = factory;
    }

    @Override public int column(int x,int z) {
        if (terrain != null && !terrain.isCurrent()) return CannonFarSurface.UNKNOWN;
        try (TerrainWorldScope ignored = terrain == null ? null : TerrainWorldSnapshot.bind(terrain)) {
            if (sampler == null) sampler = factory.get();
            int y = sampler.column(x,z);
            return terrain == null || terrain.isCurrent() ? y : CannonFarSurface.UNKNOWN;
        }
    }
}
