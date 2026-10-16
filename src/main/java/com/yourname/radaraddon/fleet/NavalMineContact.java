package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.munitions.WeaponSolids;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Mine sphere against actual loaded hull shapes, not a sparse fan of rays or the ship's empty bounds. */
public final class NavalMineContact {
 private NavalMineContact(){}
 /** 1 = contact, 0 = clear, -1 = unavailable/incomplete. Unknown is retried, never latched. */
 public static int ship(ServerLevel world,Object ship,Vec3 center,double radius){
  var yard=VsPhysics.shipLevel(world,ship);
  AABB bounds=VsPhysics.localBounds(ship);
  if(!(yard instanceof ServerLevel level)||!VsPhysics.isLiveLevel(level)||bounds==null)return -1;
  // Keep the broadphase candidate itself: do not resolve its ID through a second reflection cache.
  Vec3 o=VsPhysics.pointToLocal(ship,center,false);
  Vec3 a=VsPhysics.pointToLocal(ship,center.add(1,0,0),false);
  Vec3 b=VsPhysics.pointToLocal(ship,center.add(0,1,0),false);
  Vec3 c=VsPhysics.pointToLocal(ship,center.add(0,0,1),false);
  if(!finite(o)||!finite(a)||!finite(b)||!finite(c))return -1;
  Vec3 x=a.subtract(o),y=b.subtract(o),z=c.subtract(o);
  double det=x.dot(y.cross(z));if(!Double.isFinite(det)||Math.abs(det)<1e-12)return -1;
  Vec3 ix=y.cross(z).scale(1/det),iy=z.cross(x).scale(1/det),iz=x.cross(y).scale(1/det);
  double ex=radius*Math.sqrt(x.x*x.x+y.x*y.x+z.x*z.x);
  double ey=radius*Math.sqrt(x.y*x.y+y.y*y.y+z.y*z.y);
  double ez=radius*Math.sqrt(x.z*x.z+y.z*y.z+z.z*z.z);
  // Include neighbouring cells whose collision shapes extend beyond their unit block.
  int x0=Mth.floor(Math.max(bounds.minX-1,o.x-ex-1)),x1=Mth.floor(Math.min(bounds.maxX+1,o.x+ex+1));
  int y0=Mth.floor(Math.max(Math.max(bounds.minY-1,level.getMinBuildHeight()),o.y-ey-1));
  int y1=Mth.floor(Math.min(Math.min(bounds.maxY+1,level.getMaxBuildHeight()-1),o.y+ey+1));
  int z0=Mth.floor(Math.max(bounds.minZ-1,o.z-ez-1)),z1=Mth.floor(Math.min(bounds.maxZ+1,o.z+ez+1));
  boolean unknown=false;int visits=0;
  var pos=new BlockPos.MutableBlockPos();
  for(int bx=x0;bx<=x1;bx++)for(int bz=z0;bz<=z1;bz++){
   var chunk=level.getChunkSource().getChunkNow(bx>>4,bz>>4);
   if(chunk==null){unknown=true;continue;}
   for(int by=y0;by<=y1;by++){
    if(++visits>8192)return -1; // Work bound, never a guessed hit or a permanent disabled flag.
    pos.set(bx,by,bz);var state=chunk.getBlockState(pos);
    if(WeaponSolids.passesThrough(state))continue;
    for(AABB shape:state.getCollisionShape(level,pos).toAabbs()){
     Vec3 delta=new Vec3(Mth.clamp(o.x-bx,shape.minX,shape.maxX)+bx-o.x,
         Mth.clamp(o.y-by,shape.minY,shape.maxY)+by-o.y,
         Mth.clamp(o.z-bz,shape.minZ,shape.maxZ)+bz-o.z);
     // VS frames have orthogonal axes (rotation/scale); nearest local box point remains nearest in world space.
     double dx=delta.dot(ix),dy=delta.dot(iy),dz=delta.dot(iz);
     if(dx*dx+dy*dy+dz*dz<=radius*radius+1e-8)return 1;
    }
   }
  }
  return unknown?-1:0;
 }
 private static boolean finite(Vec3 p){return p!=null&&Double.isFinite(p.lengthSqr());}
}
