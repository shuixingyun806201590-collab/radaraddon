package com.yourname.radaraddon.gps;

import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.levelgen.*;

/** Owned by the single GPS worker; never invokes a live world's generator or loads chunks. */
final class GpsSeedSampler {
    private final GpsSeedBlueprint data;
    private final NoiseBasedChunkGenerator generator;
    private final RandomState random;
    GpsSeedSampler(GpsSeedBlueprint data){
        this.data=data;generator=new NoiseBasedChunkGenerator(data.biomes(),data.settings());
        random=RandomState.create(data.settings().value(),data.noises(),data.seed());
    }
    GpsMapSample sample(int x,int z,int step){
        int available=generator.getBaseHeight(x,z,Heightmap.Types.WORLD_SURFACE_WG,data.height(),random);
        int y=Math.max(data.height().getMinBuildHeight(),Math.min(data.height().getMaxBuildHeight()-1,available-1));
        var holder=generator.getBiomeSource().getNoiseBiome(x>>2,y>>2,z>>2,random.sampler());var biome=holder.value();
        boolean water=y<data.sea()&&(holder.is(BiomeTags.IS_OCEAN)||holder.is(BiomeTags.IS_RIVER)||holder.is(BiomeTags.IS_BEACH));
        int rgb=water?mix(biome.getWaterColor(),0x1A3A58,.25f):biome.getGrassColor(x,z);
        if(!water){
            if(holder.is(BiomeTags.IS_BEACH))rgb=mix(rgb,0xC9BD87,.65f);
            else if(y>data.sea()+100)rgb=mix(rgb,0xC5C9BD,.50f);
        }
        return new GpsMapSample(x,z,step,0xff000000|rgb,y);
    }
    private static int mix(int a,int b,float t){return ((int)(((a>>16)&255)*(1-t)+((b>>16)&255)*t)<<16)|((int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t)<<8)|(int)((a&255)*(1-t)+(b&255)*t);}
}
