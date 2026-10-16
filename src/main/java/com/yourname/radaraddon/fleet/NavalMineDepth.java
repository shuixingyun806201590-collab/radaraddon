package com.yourname.radaraddon.fleet;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Server buoyancy target, measured from the local water surface; never requests a chunk. */
public record NavalMineDepth(double feet,boolean limited) {
 public static final int MAX=20;
 public static NavalMineDepth resolve(Level level,AABB body,double trim,int depth){
  if(!(level instanceof net.minecraft.server.level.ServerLevel server))return new NavalMineDepth(Double.NaN,true);
  double cx=(body.minX+body.maxX)*.5,cz=(body.minZ+body.maxZ)*.5;
  BlockPos origin=BlockPos.containing(cx,body.minY,cz);
  if(!level.hasChunkAt(origin))return new NavalMineDepth(Double.NaN,true);
  var chunk=server.getChunkSource().getChunkNow(origin.getX()>>4,origin.getZ()>>4);
  if(chunk==null)return new NavalMineDepth(Double.NaN,true);
  int top=origin.getY();
  while(top<level.getMaxBuildHeight()&&chunk.getFluidState(new BlockPos(origin.getX(),top,origin.getZ())).is(FluidTags.WATER))top++;
  if(top==origin.getY()||top>=level.getMaxBuildHeight())return new NavalMineDepth(Double.NaN,true);
  double surface=top; // Same surface trim as existing mines; zero preserves their floating appearance.
  double requested=surface-trim-Mth.clamp(depth,0,MAX),floor=requested;
  int low=Math.max(level.getMinBuildHeight(),Mth.floor(requested)-1);
  var p=new BlockPos.MutableBlockPos();
  for(int x=Mth.floor(body.minX+1e-4);x<=Mth.floor(body.maxX-1e-4);x++)
   for(int z=Mth.floor(body.minZ+1e-4);z<=Mth.floor(body.maxZ-1e-4);z++){
    var col=server.getChunkSource().getChunkNow(x>>4,z>>4);
    if(col==null)return new NavalMineDepth(Double.NaN,true);
    for(int y=top-1;y>=low;y--){
     p.set(x,y,z);var state=col.getBlockState(p);boolean solid=false;
     for(AABB shape:state.getCollisionShape(level,p).toAabbs()){
      if(shape.maxX+x<=body.minX||shape.minX+x>=body.maxX||shape.maxZ+z<=body.minZ||shape.minZ+z>=body.maxZ)continue;
      floor=Math.max(floor,y+shape.maxY+.03);solid=true;
     }
     // A dry pocket is not a route to a separate water layer below it.
     if(!solid&&!col.getFluidState(p).is(FluidTags.WATER))floor=Math.max(floor,y+1.03);
    }
   }
  if(floor>surface-trim)return new NavalMineDepth(Double.NaN,true); // No fitting water space: hold, do not rise onto shore.
  return new NavalMineDepth(floor,floor>requested+.01);
 }
}
