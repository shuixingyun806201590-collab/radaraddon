package com.yourname.radaraddon.fleet;

import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
/** Same metre coordinates as FleetModels. +Z model dorsal becomes world +Y on horizontal racks. */
public final class FleetLaunchGeometry {
 private FleetLaunchGeometry(){}
 public static Vec3 offset(FleetLauncherKind k,int cell){
  return switch(k){
   case VLS -> new Vec3(-1.38+.92*(cell%4),.45,cell<4?-.46:.46);
   case ONIKS_TUBE -> new Vec3(0,9.2,0);
   case ONIKS_TWIN -> new Vec3(cell==0?-.65:.65,9.4,0);
   case SPIKE_BOX -> new Vec3(0,0,-.95);
   case SPIKE_TWIN -> new Vec3(cell==0?-.192:.192,0,-.95);
   case HARPOON_RACK -> new Vec3(0,-1.05,-2.375);
   case TERMIT_RACK,TERMIT_BOX -> new Vec3(0,2.653,-3.209);
  };
 }
 public static Vec3 rotate(Vec3 v,Direction f){return switch(f){case SOUTH->new Vec3(-v.x,v.y,-v.z);case EAST->new Vec3(-v.z,v.y,v.x);case WEST->new Vec3(v.z,v.y,-v.x);default->v;};}
}
