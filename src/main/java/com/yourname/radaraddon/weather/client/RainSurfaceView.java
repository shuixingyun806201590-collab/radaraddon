package com.yourname.radaraddon.weather.client;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/** Collision/fluid queries cannot turn a visual rain impact into an unloaded-neighbour chunk request. */
final class RainSurfaceView implements BlockGetter {
 private LevelChunk chunk;
 private int minY,height;
 void bind(LevelChunk value,int minimum,int size){chunk=value;minY=minimum;height=size;}
 void clear(){chunk=null;}
 private boolean contains(BlockPos pos){return chunk!=null&&pos.getY()>=minY&&pos.getY()<minY+height
   &&pos.getX()>>4==chunk.getPos().x&&pos.getZ()>>4==chunk.getPos().z;}
 @Override public BlockState getBlockState(BlockPos pos){return contains(pos)?chunk.getBlockState(pos):Blocks.AIR.defaultBlockState();}
 @Override public FluidState getFluidState(BlockPos pos){return contains(pos)?chunk.getFluidState(pos):Fluids.EMPTY.defaultFluidState();}
 @Override public BlockEntity getBlockEntity(BlockPos pos){return contains(pos)?chunk.getBlockEntities().get(pos):null;}
 @Override public int getHeight(){return height;}
 @Override public int getMinBuildHeight(){return minY;}
}
