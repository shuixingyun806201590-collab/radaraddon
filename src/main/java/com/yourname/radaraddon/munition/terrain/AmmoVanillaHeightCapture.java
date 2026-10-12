package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Objects;
import java.util.Set;

/**
 * Main-thread gate for the vanilla noise column. Custom generators, missing settings keys,
 * and density functions outside reviewed Minecraft levelgen classes stay unsupported.
 */
public final class AmmoVanillaHeightCapture {
    static final Set<String> VANILLA_SETTINGS = Set.of(
            "minecraft:overworld",
            "minecraft:large_biomes",
            "minecraft:amplified",
            "minecraft:nether",
            "minecraft:end",
            "minecraft:caves",
            "minecraft:floating_islands");

    private AmmoVanillaHeightCapture() {}

    /** Zero means this level is not a reviewed vanilla noise dimension. */
    public static int fingerprint(ServerLevel level) {
        NoiseBasedChunkGenerator noise = vanillaGenerator(level);
        if (noise == null) return 0;
        String id = settingsId(noise.generatorSettings());
        if (id == null || !VANILLA_SETTINGS.contains(id)) return 0;
        RandomState random = level.getChunkSource().randomState();
        int hash = Objects.hash(id, level.getMinBuildHeight(), level.getHeight(), level.getSeaLevel(),
                level.getSeed(), System.identityHashCode(random), System.identityHashCode(noise));
        return hash == 0 ? 1 : hash;
    }

    /** Captures generator identity, dimension height, random state, and config version. */
    public static AmmoHeightCapture tryCapture(ServerLevel level) {
        int fingerprint = fingerprint(level);
        if (fingerprint == 0) return null;
        NoiseBasedChunkGenerator noise = vanillaGenerator(level);
        if (noise == null) return null;
        RandomState random = level.getChunkSource().randomState();
        if (random == null || !vanillaRouter(random.router())) return null;
        LevelHeightAccessor height = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
        return new AmmoHeightCapture(new AmmoVanillaHeightColumn(noise.getBiomeSource(), noise.generatorSettings(),
                level.registryAccess().lookupOrThrow(Registries.NOISE), level.getSeed(), height), fingerprint);
    }

    static boolean vanillaFunction(Class<?> type) {
        if (type == null) return false;
        String name = type.getName();
        return name.startsWith("net.minecraft.world.level.levelgen.DensityFunctions")
                || name.startsWith("net.minecraft.world.level.levelgen.synth.")
                || "net.minecraft.world.level.levelgen.Beardifier".equals(name);
    }

    private static NoiseBasedChunkGenerator vanillaGenerator(ServerLevel level) {
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        if (generator == null || generator.getClass() != NoiseBasedChunkGenerator.class) return null;
        return (NoiseBasedChunkGenerator) generator;
    }

    private static String settingsId(Holder<NoiseGeneratorSettings> settings) {
        if (settings == null) return null;
        return settings.unwrapKey().map(key -> key.location().toString()).orElse(null);
    }

    private static boolean vanillaRouter(NoiseRouter router) {
        if (router == null) return false;
        AmmoDensityReview review = new AmmoDensityReview();
        DensityFunction[] parts = {
                router.barrierNoise(), router.fluidLevelFloodednessNoise(), router.fluidLevelSpreadNoise(),
                router.lavaNoise(), router.temperature(), router.vegetation(), router.continents(),
                router.erosion(), router.depth(), router.ridges(), router.initialDensityWithoutJaggedness(),
                router.finalDensity(), router.veinToggle(), router.veinRidged(), router.veinGap()
        };
        for (DensityFunction part : parts) {
            if (part == null) return false;
            try {
                part.mapAll(review);
            } catch (Throwable ignored) {
                return false;
            }
            if (!review.allowed) return false;
        }
        return true;
    }
}
