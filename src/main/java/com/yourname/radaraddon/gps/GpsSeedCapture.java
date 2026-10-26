package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.*;
import java.util.Set;

final class GpsSeedCapture {
    private static final Set<String> SETTINGS=Set.of("minecraft:overworld","minecraft:large_biomes","minecraft:amplified");
    private static final Set<String> BIOMES=Set.of("net.minecraft.world.level.biome.MultiNoiseBiomeSource","net.minecraft.world.level.biome.FixedBiomeSource","net.minecraft.world.level.biome.CheckerboardColumnBiomeSource");
    private GpsSeedCapture(){}
    static GpsSeedBlueprint capture(ServerLevel level){
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level))return null;
        if(level.getHeight()<=0||level.getHeight()>4096||level.getMinBuildHeight()<Short.MIN_VALUE||level.getMaxBuildHeight()>Short.MAX_VALUE)return null;
        var generator=level.getChunkSource().getGenerator();
        if(generator==null||generator.getClass()!=NoiseBasedChunkGenerator.class)return null;
        NoiseBasedChunkGenerator noise=(NoiseBasedChunkGenerator)generator;
        String id=noise.generatorSettings().unwrapKey().map(k->k.location().toString()).orElse("");
        if(!SETTINGS.contains(id)||!BIOMES.contains(noise.getBiomeSource().getClass().getName()))return null;
        RandomState random=level.getChunkSource().randomState();if(random==null)return null;
        NoiseRouter r=random.router();GpsDensityReview review=new GpsDensityReview();
        DensityFunction[] functions={r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),r.finalDensity(),r.veinToggle(),r.veinRidged(),r.veinGap()};
        try{for(DensityFunction f:functions){if(f==null)return null;f.mapAll(review);}}catch(RuntimeException e){return null;}
        if(!review.supported)return null;
        return new GpsSeedBlueprint(noise.getBiomeSource(),noise.generatorSettings(),level.registryAccess().lookupOrThrow(Registries.NOISE),
                level.getSeed(),LevelHeightAccessor.create(level.getMinBuildHeight(),level.getHeight()),level.getSeaLevel());
    }
}
