package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.RadarAddonMod;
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
        if(level.getHeight()<=0||level.getHeight()>4096||level.getMinBuildHeight()<Short.MIN_VALUE||level.getMaxBuildHeight()>Short.MAX_VALUE)return unavailable(level,"height range");
        var generator=level.getChunkSource().getGenerator();
        if(generator==null||generator.getClass()!=NoiseBasedChunkGenerator.class)return unavailable(level,"generator "+(generator==null?"null":generator.getClass().getName()));
        NoiseBasedChunkGenerator noise=(NoiseBasedChunkGenerator)generator;
        String id=noise.generatorSettings().unwrapKey().map(k->k.location().toString()).orElse("");
        if(!SETTINGS.contains(id))return unavailable(level,"noise settings "+id);
        String biomeSource=noise.getBiomeSource().getClass().getName();
        if(!BIOMES.contains(biomeSource))return unavailable(level,"biome source "+biomeSource);
        RandomState random=level.getChunkSource().randomState();if(random==null)return unavailable(level,"no RandomState");
        NoiseRouter r=random.router();GpsDensityReview review=new GpsDensityReview();
        DensityFunction[] functions={r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),r.finalDensity(),r.veinToggle(),r.veinRidged(),r.veinGap()};
        try{for(DensityFunction f:functions){if(f==null)return unavailable(level,"missing density function");f.mapAll(review);}}
        catch(RuntimeException e){return unavailable(level,"density graph "+e);}
        if(review.unknownClass!=null)return unavailable(level,"density implementation "+review.unknownClass);
        return new GpsSeedBlueprint(noise.getBiomeSource(),noise.generatorSettings(),level.registryAccess().lookupOrThrow(Registries.NOISE),
                level.getSeed(),LevelHeightAccessor.create(level.getMinBuildHeight(),level.getHeight()),level.getSeaLevel());
    }
    private static GpsSeedBlueprint unavailable(ServerLevel level,String reason){
        RadarAddonMod.LOGGER.info("[GpsMap] Seed preview unavailable for {} ({})",level.dimension().location(),reason);
        return null;
    }
}
