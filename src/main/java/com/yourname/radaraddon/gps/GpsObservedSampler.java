package com.yourname.radaraddon.gps;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Common-side surface sampler: bounded reads from an already-loaded chunk, no textures or client classes. */
public final class GpsObservedSampler{
    private GpsObservedSampler(){}
    public static GpsMapSample sample(Level level,LevelChunk chunk,int index){
        int lx=index&15,lz=index>>4,wx=chunk.getPos().getMinBlockX()+lx,wz=chunk.getPos().getMinBlockZ()+lz,min=level.getMinBuildHeight();
        int top=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,lx,lz);if(top<=min+1)top=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,lx,lz);
        if(top<=min+1)return new GpsMapSample(wx,wz,1,0xff070b10,min);
        BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos(wx,top,wz);BlockState state=chunk.getBlockState(p);
        for(int n=0;n<16&&top>min&&skip(state);n++){p.setY(--top);state=chunk.getBlockState(p);}
        var biome=chunk.getNoiseBiome(wx>>2,top>>2,wz>>2).value();
        int rgb;
        if(state.getFluidState().is(FluidTags.WATER)){
            int depth=1;
            for(int n=1;n<=24&&top-n>=min;n++){p.setY(top-n);BlockState below=chunk.getBlockState(p);if(!below.isAir()&&!below.getFluidState().is(FluidTags.WATER))break;depth=n+1;}
            double t=Math.min(1,depth/12.0);t*=t;rgb=mix(mix(biome.getWaterColor(),0x3a6ea8,.28),mix(0x1a3a58,biome.getWaterColor(),.35),t);
        }else{
            p.setY(top);
            if(state.is(BlockTags.LEAVES))rgb=biome.getFoliageColor();
            else if(state.getBlock() instanceof GrassBlock)rgb=biome.getGrassColor(wx,wz);
            else rgb=state.getMapColor(level,p).col;
            if(rgb==0)rgb=0x9aa3a8;
        }
        return new GpsMapSample(wx,wz,1,0xff000000|rgb,top);
    }
    private static boolean skip(BlockState s){return s.isAir()||s.is(Blocks.BARRIER)||s.is(Blocks.LIGHT)||s.is(Blocks.STRUCTURE_VOID);}
    private static int mix(int a,int b,double t){return (int)(((a>>16)&255)*(1-t)+((b>>16)&255)*t)<<16|(int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t)<<8|(int)((a&255)*(1-t)+(b&255)*t);}
}
