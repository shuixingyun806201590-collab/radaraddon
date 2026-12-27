package com.yourname.radaraddon.weather.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.Level;

/** The same collision/fluid-height choice used by vanilla rain, behind a loaded-only block view. */
final class RainSurface {
 private final RainSurfaceView view=new RainSurfaceView();
 private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
 double height;
 int kind;
 boolean openWater;
 boolean read(Level level,LevelChunk chunk,int bx,int bz,double px,double pz,int roof){
  kind=0;openWater=false;
  if(roof<=level.getMinBuildHeight()||roof>level.getMaxBuildHeight())return false;
  pos.set(bx,roof-1,bz);view.bind(chunk,level.getMinBuildHeight(),level.getHeight());
  try{
   var state=view.getBlockState(pos);var fluid=view.getFluidState(pos);
   if(fluid.is(FluidTags.LAVA))return false;
   var shape=state.getCollisionShape(view,pos);
   // VoxelShape.max(Y, first, second) takes Z then X, including asymmetric stair shapes.
   double solid=shape.isEmpty()?Double.NEGATIVE_INFINITY:shape.max(Direction.Axis.Y,pz-bz,px-bx);
   double water=fluid.is(FluidTags.WATER)?fluid.getHeight(view,pos):Double.NEGATIVE_INFINITY;
   double surface=Math.max(solid,water);
   if(!Double.isFinite(surface)||surface<=0)return false;
   height=pos.getY()+surface+.012;kind=water>=solid?RainImpactPool.WATER:RainImpactPool.GROUND;
   openWater=shape.isEmpty()&&kind==RainImpactPool.WATER;
   return true;
  }finally{view.clear();}
 }
}
