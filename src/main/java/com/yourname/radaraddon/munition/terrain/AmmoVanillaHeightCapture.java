package com.yourname.radaraddon.munition.terrain;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.worldgen.continent.ContinentField;
import com.yourname.radaraddon.worldgen.continent.ContinentWorldOverlay;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneFieldFunction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Set;

/**
 * Main-thread gate for the reviewed noise column. Vanilla functions and this mod's TERR-1/TERR-2 fields are accepted; the
 * latter require the current overworld's immutable terrain snapshot. Unknown generators/settings/functions stay unsupported.
 */
public final class AmmoVanillaHeightCapture {
    static final Set<String> VANILLA_SETTINGS = Set.of(
            "overworld",
            "large_biomes",
            "amplified",
            "nether",
            "end",
            "caves",
            "floating_islands");

    private AmmoVanillaHeightCapture() {}

    /** Zero means this level is not a reviewed vanilla noise dimension. */
    public static int fingerprint(ServerLevel level) {
        NoiseBasedChunkGenerator noise = vanillaGenerator(level);
        if (noise == null) return 0;
        var settings = ContinentWorldOverlay.originalSettings(noise);
        if (settings == null) return 0;
        var key = settings instanceof net.minecraft.core.Holder.Reference<?> reference
                ? reference.key() : settings.unwrapKey().orElse(null);
        if (key == null) return 0;
        var id = key.location();
        if (!"minecraft".equals(id.getNamespace()) || !VANILLA_SETTINGS.contains(id.getPath())) return 0;
        RandomState random = level.getChunkSource().randomState();
        int hash = 31 + id.hashCode();
        hash = 31 * hash + level.getMinBuildHeight();
        hash = 31 * hash + level.getHeight();
        hash = 31 * hash + level.getSeaLevel();
        hash = 31 * hash + Long.hashCode(level.getSeed());
        hash = 31 * hash + System.identityHashCode(random);
        hash = 31 * hash + System.identityHashCode(noise);
        TerrainWorldSnapshot terrain = terrainSnapshot(level);
        if (terrain != null) hash = 31 * hash + System.identityHashCode(terrain);
        return hash == 0 ? 1 : hash;
    }

    /** Captures generator identity, dimension height, random state, and config version. */
    public static AmmoHeightCapture tryCapture(ServerLevel level) {
        int fingerprint = fingerprint(level);
        if (fingerprint == 0) return null;
        NoiseBasedChunkGenerator noise = vanillaGenerator(level);
        if (noise == null) return null;
        RandomState random = level.getChunkSource().randomState();
        if (random == null) return null;
        TerrainWorldSnapshot terrain = terrainSnapshot(level);
        AmmoDensityReview review = reviewedRouter(random.router(), terrain);
        if (review == null) return null;
        TerrainWorldSnapshot captured = review.usesTerrain ? terrain : null;
        if (captured != null && !captured.isCurrent(level.getServer(), level.getSeed())) return null;
        LevelHeightAccessor height = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
        return new AmmoHeightCapture(new AmmoVanillaHeightColumn(noise.getBiomeSource(), noise.generatorSettings(),
                level.registryAccess().lookupOrThrow(Registries.NOISE), level.getSeed(), height, captured), fingerprint);
    }

    /**
     * Roads rebuild RandomState from the immutable generator recipe, never from live
     * router wrappers. Admit that recipe only for our current regional overworld.
     * This does not change the live-router gate used by ammo, ships or seed preview.
     */
    public static TerrainWorldSnapshot reviewedRoadRecipe(ServerLevel level) {
        if (fingerprint(level) == 0) return null;
        NoiseBasedChunkGenerator noise = vanillaGenerator(level);
        TerrainWorldSnapshot terrain = terrainSnapshot(level);
        if (noise == null || terrain == null || terrain.table() == null || terrain.guide() == null) return null;
        var original = ContinentWorldOverlay.originalSettings(noise);
        if (!original.is(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD)) return null;
        NoiseRouter recipe = noise.generatorSettings().value().noiseRouter();
        if (!com.yourname.radaraddon.worldgen.continent.ContinentRegionDensity.belongsTo(
                recipe.finalDensity(), terrain)) return null;
        AmmoDensityReview review = reviewedRouter(recipe, terrain);
        return review != null && review.usesTerrain && terrain.isCurrent(level.getServer(), level.getSeed())
                ? terrain : null;
    }

    private static TerrainWorldSnapshot terrainSnapshot(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD ? TerrainWorldSnapshot.capture(level.getServer(), level.getSeed()) : null;
    }

    static boolean vanillaFunction(Class<?> type) {
        if (type == null) return false;
        String name = type.getName();
        return name.startsWith("net.minecraft.world.level.levelgen.DensityFunctions")
                || name.startsWith("net.minecraft.world.level.levelgen.synth.")
                || "net.minecraft.world.level.levelgen.Beardifier".equals(name);
    }

    /** Exact reviewed implementations only; their child functions still pass through the complete visitor below. */
    static boolean terrainFunction(Class<?> type, TerrainWorldSnapshot terrain) {
        if (type == null || terrain == null || !terrain.isCurrent() || terrain.table() == null) return false;
        return type == ZoneFieldFunction.class || type == ContinentField.class && terrain.guide() != null;
    }

    private static NoiseBasedChunkGenerator vanillaGenerator(ServerLevel level) {
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        if (generator == null || generator.getClass() != NoiseBasedChunkGenerator.class) return null;
        return (NoiseBasedChunkGenerator) generator;
    }

    static AmmoDensityReview reviewedRouter(NoiseRouter router, TerrainWorldSnapshot terrain) {
        return reviewedRouter(router,terrain,null);
    }

    // Carry the first failing component back to /campaign roads status. No changes to ammo admission.
    public record RoadRecipe(boolean accepted, TerrainWorldSnapshot terrain, String detail) {}

    /** Road workers construct a new RandomState. Check the actual recipe, not the registry namespace
     * or the runtime router (which can contain server-only optimizer wrappers). */
    public static RoadRecipe roadRecipe(ServerLevel level) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("road capture off server thread");
        var generator = level.getChunkSource().getGenerator();
        var noise = vanillaGenerator(level);
        if (noise == null) return new RoadRecipe(false,null,"generator=" + generator.getClass().getName()
                + (generator instanceof NoiseBasedChunkGenerator ? " (non-live or subclass)" : ""));
        var original = ContinentWorldOverlay.originalSettings(noise);
        String id = original == null ? "missing" : original.unwrapKey().map(k -> k.location().toString()).orElse("inline");
        TerrainWorldSnapshot terrain = terrainSnapshot(level);
        var recipe = noise.generatorSettings().value().noiseRouter();
        StringBuilder reason = new StringBuilder();
        AmmoDensityReview review = reviewedRouter(recipe, terrain, reason);
        if (review == null) return new RoadRecipe(false,null,id+" "+reason);
        if (review.usesTerrain && (terrain == null || !terrain.isCurrent(level.getServer(),level.getSeed())))
            return new RoadRecipe(false,null,id+" stale terrain snapshot");
        return new RoadRecipe(true,review.usesTerrain ? terrain : null,id+(review.usesTerrain ? " + regional" : ""));
    }

    private static AmmoDensityReview reviewedRouter(NoiseRouter router, TerrainWorldSnapshot terrain, StringBuilder why) {
        if (router == null) {
            if (why != null) why.append("missing router");
            return null;
        }
        AmmoDensityReview review = new AmmoDensityReview(terrain);
        DensityFunction[] parts = {
                router.barrierNoise(), router.fluidLevelFloodednessNoise(), router.fluidLevelSpreadNoise(),
                router.lavaNoise(), router.temperature(), router.vegetation(), router.continents(),
                router.erosion(), router.depth(), router.ridges(), router.initialDensityWithoutJaggedness(),
                router.finalDensity(), router.veinToggle(), router.veinRidged(), router.veinGap()
        };
        for (int i=0;i<parts.length;i++) {
            DensityFunction part=parts[i];
            if (part == null) {
                if (why != null) why.append("missing component #").append(i);
                return null;
            }
            try {
                part.mapAll(review);
            } catch (Throwable ignored) {
                if (why != null) why.append("component #").append(i).append(" traversal: ").append(ignored.getClass().getName());
                return null;
            }
            if (!review.allowed) {
                if (why != null) why.append("component #").append(i).append(" rejected ").append(review.rejected);
                return null;
            }
        }
        return review;
    }
}

