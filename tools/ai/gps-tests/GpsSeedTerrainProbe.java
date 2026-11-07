package com.yourname.radaraddon.gps;

import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

/** Runs without a server, loaded chunk, render thread or client texture reload. */
public final class GpsSeedTerrainProbe {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var registries=VanillaRegistries.createLookup();
        var noises=registries.lookupOrThrow(Registries.NOISE);
        var biomes=MultiNoiseBiomeSource.createFromPreset(registries.lookupOrThrow(
                Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var height=LevelHeightAccessor.create(-64,384);
        int samples=0,wet=0,dry=0;
        for(var id:java.util.List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.LARGE_BIOMES,NoiseGeneratorSettings.AMPLIFIED)){
            var settings=registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(id);
            var random=RandomState.create(settings.value(),noises,1234L);
            var review=new GpsDensityReview();
            random.router().mapAll(review);
            require(review.unknownClass==null,"vanilla density router rejected");
            var source=new NoiseBasedChunkGenerator(biomes,settings);
            var sampler=new GpsSeedSampler(new GpsSeedBlueprint(biomes,settings,noises,1234,height,63));
            var outside=LevelHeightAccessor.create(512,16);
            var voidSampler=new GpsSeedSampler(new GpsSeedBlueprint(biomes,settings,noises,1234,outside,63));
            var empty=voidSampler.sample(0,0,128);
            require(empty.argb()==0&&empty.y()==512,"empty column must stay transparent at the dimension floor");
            for(int x=0;x<8192;x+=512){
                var actual=sampler.sample(x,x,128);
                var column=source.getBaseColumn(x,x,height,random);
                int y=height.getMaxBuildHeight()-1;
                while(y>height.getMinBuildHeight()&&column.getBlock(y).isAir())y--;
                require(actual.y()==y,"wrong elevation at "+id+" "+x);
                require((actual.argb()>>>24)==255&&(actual.argb()&0xffffff)!=0,"black or empty column at "+id+" "+x);
                if(column.getBlock(y).is(Blocks.WATER)){
                    wet++;
                    var biome=biomes.getNoiseBiome(x>>2,y>>2,x>>2,random.sampler()).value();
                    int color=biome.getWaterColor();
                    int r=(((color>>16)&255)*3+0x1a)/4,g=(((color>>8)&255)*3+0x3a)/4,b=((color&255)*3+0x58)/4;
                    require(actual.argb()==(0xff000000|r<<16|g<<8|b),"water miscolored at "+id+" "+x);
                }else dry++;
                samples++;
            }
        }
        require(wet>0&&dry>0,"missing land or water input");
        System.out.printf("PASS: %d Forge seed columns (%d water, %d land) and 3 empty columns, three generator presets%n",samples,wet,dry);
    }

    private static void require(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
