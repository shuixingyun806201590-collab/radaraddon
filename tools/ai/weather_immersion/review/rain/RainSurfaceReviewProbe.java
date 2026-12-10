package com.yourname.radaraddon.weather.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Independent asymmetric-shape probe; actual production RainSurface and official MC shapes. */
public final class RainSurfaceReviewProbe {
 public static void main(String[] args) {
  RainBehaviorChecks.bootstrap();
  var world=RainBehaviorChecks.world();
  var chunk=world.chunks.chunk;
  RainSurface surface=new RainSurface();
  RainSurfaceView view=new RainSurfaceView();
  view.bind(chunk,world.getMinBuildHeight(),world.getHeight());
  int checks=0,mismatches=0;
  for(Direction facing:new Direction[]{Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST}) {
   chunk.material=Blocks.STONE_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
   var shape=chunk.material.getCollisionShape(view,new BlockPos(2,63,2));
   for(double x:new double[]{.2,.8})for(double z:new double[]{.2,.8}) {
    double expectedTop=Double.NEGATIVE_INFINITY;
    for(var box:shape.toAabbs())if(x>=box.minX&&x<box.maxX&&z>=box.minZ&&z<box.maxZ)expectedTop=Math.max(expectedTop,box.maxY);
    boolean actual=surface.read(world,chunk,2,2,2+x,2+z,64);
    double expected=63+expectedTop+.012;
    boolean same=actual==Double.isFinite(expectedTop)&&(!actual||Math.abs(surface.height-expected)<1e-6);
    checks++;if(!same)mismatches++;
    System.out.printf("facing=%s x=%.1f z=%.1f expected=%.3f actual=%.3f actual_present=%s match=%s%n",facing,x,z,expected,surface.height,actual,same);
   }
  }
  view.clear();
  System.out.printf("checks=%d mismatches=%d actualProduction=RainSurface actualMC=VoxelShape,BlockState controlledBoundary=world,chunk%n",checks,mismatches);
  if(mismatches!=0)throw new AssertionError("Asymmetric stair splash height mismatches: "+mismatches);
 }
}
