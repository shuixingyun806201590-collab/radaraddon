package com.yourname.radaraddon.gps;

import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.levelgen.*;

/** Owned by the single GPS worker; never invokes a live world's generator or loads chunks. */
final class GpsSeedSampler {
    private final GpsSeedBlueprint data;
    private final NoiseBasedChunkGenerator generator;
    private RandomState random;
    private final GpsSeedNoisePlan noisePlan = new GpsSeedNoisePlan();
    GpsSeedSampler(GpsSeedBlueprint data){
        this.data=data;generator=new NoiseBasedChunkGenerator(data.biomes(),data.settings());
        random=noisePlan.seed(data);
    }
    GpsMapSample sample(int x,int z,int step){
        net.minecraft.world.level.NoiseColumn column;
        try {
            column=generator.getBaseColumn(x,z,data.height(),random);
        } catch (RuntimeException | LinkageError incompatible) {
            if (!noisePlan.active()) throw incompatible;
            noisePlan.discard(incompatible);
            random=RandomState.create(data.settings().value(),data.noises(),data.seed());
            column=generator.getBaseColumn(x,z,data.height(),random);
        } finally {
            noisePlan.clearColumn();
        }
        int bottom=data.height().getMinBuildHeight();
        if(column==null)return new GpsMapSample(x,z,step,0,bottom);
        int y=data.height().getMaxBuildHeight();
        BlockState surface;
        do{
            if(y<=bottom)return new GpsMapSample(x,z,step,0,bottom);
            surface=column.getBlock(--y);
        }while(surface==null||surface.isAir());
        var holder=generator.getBiomeSource().getNoiseBiome(x>>2,y>>2,z>>2,random.sampler());var biome=holder.value();
        boolean water=surface.is(Blocks.WATER)||surface.getFluidState().getType().isSame(Fluids.WATER);
        int rgb=water?mix(biome.getWaterColor(),0x1A3A58,.25f):landColor(biome,x,z);
        if(!water){
            if(holder.is(BiomeTags.IS_BEACH))rgb=mix(rgb,0xC9BD87,.65f);
            else if(y>data.sea()+100)rgb=mix(rgb,0xC5C9BD,.50f);
        }
        // Opaque pure black on old SEED tiles denotes a missing server-side grass palette.
        // Preserve intentional black biome tints visually without reusing that legacy value.
        return new GpsMapSample(x,z,step,0xff000000|(rgb==0?0x010101:rgb),y);
    }
    // Vanilla's grass texture is installed by a client resource reload. Dedicated servers
    // otherwise read a zero-filled colormap. Use biome climate and its explicit tint instead.
    private static int landColor(Biome biome,int x,int z){
        var climate=biome.getModifiedClimateSettings();
        float heat=Math.max(0,Math.min(1,climate.temperature()));
        float wet=Math.max(0,Math.min(1,climate.downfall()));
        int palette=mix(0x889C75,mix(0xB5AB62,0x4E9254,wet),heat);
        var effects=biome.getSpecialEffects();
        return effects.getGrassColorModifier().modifyColor(x,z,effects.getGrassColorOverride().orElse(palette));
    }
    private static int mix(int a,int b,float t){return ((int)(((a>>16)&255)*(1-t)+((b>>16)&255)*t)<<16)|((int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t)<<8)|(int)((a&255)*(1-t)+(b&255)*t);}
}
