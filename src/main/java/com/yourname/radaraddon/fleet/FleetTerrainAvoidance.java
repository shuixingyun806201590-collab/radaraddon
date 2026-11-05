package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Server-only loaded-terrain lookahead. Does not query shipyard grids or request terrain generation. */
public final class FleetTerrainAvoidance {
 private FleetTerrainAvoidance(){}
 public static Vec3 course(Entity e,Vec3 pos,Vec3 aim,Vec3 target,double speed){
  Vec3 course=aim.subtract(pos);double horizontal=Math.hypot(course.x,course.z);
  double remaining=Math.hypot(target.x-pos.x,target.z-pos.z);
  if(horizontal<1e-8||remaining<=24||!(e.level() instanceof ServerLevel level)
     ||!VS2ReflectionHelper.isLiveMinecraftLevel(level))return course;
  var n=e.getPersistentData();long now=level.getGameTime(),previous=n.getLong("FleetTerrainAt");
  double slope;
  if(n.contains("FleetTerrainAt")&&now>=previous&&now-previous<4){slope=n.getDouble("FleetTerrainSlope");}
  else{
   FleetTerrainResult result=FleetTerrainCourse.scan(pos.x,pos.y,pos.z,course.x,course.z,remaining,speed,target.y,(x,z)->{
    int bx=(int)Math.floor(x),bz=(int)Math.floor(z);
    var chunk=level.getChunkSource().getChunkNow(bx>>4,bz>>4);
    return chunk==null?Integer.MIN_VALUE:chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15)+1;
   });
   slope=result.slope();n.putLong("FleetTerrainAt",now);n.putDouble("FleetTerrainSlope",slope);
   n.putBoolean("FleetTerrainUnknown",result.unknown());
  }
  return new Vec3(course.x,Math.max(course.y,horizontal*slope),course.z);
 }
}
