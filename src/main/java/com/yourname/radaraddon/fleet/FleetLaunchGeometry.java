package com.yourname.radaraddon.fleet;

import net.minecraft.core.*;
import net.minecraft.world.phys.Vec3;
/** Same metre coordinates as FleetModels. +Z model dorsal becomes world +Y on horizontal racks. */
public final class FleetLaunchGeometry {
 private FleetLaunchGeometry(){}
 public static Vec3 offset(FleetLauncherKind k,int cell){
  if(k.sam()){var s=SamCatalog.get(k);return s.center(cell).add(s.direction(cell).scale(k.round.halfLength())).subtract(0,.5,0);}
  if(k==FleetLauncherKind.VLS)return FleetOniksGeometry.vlsCenter(cell).add(0,k.round.halfLength(),0).subtract(.5,.5,.5);
  return FleetVisualFit.of(k).offset(authoredOffset(k,cell));
 }
 private static Vec3 authoredOffset(FleetLauncherKind k,int cell){
  if(k==FleetLauncherKind.VIKHR_APU6)return Apu6Geometry.muzzle(cell);
  // Nose tips of the four drawn rounds (tools/ai/import_sea_sparrow.py), relative to the anchor block centre.
  if(k==FleetLauncherKind.SEA_SPARROW_QUAD)return new Vec3(cell%2==0?.89:.11,cell<2?.722:-.058,-3.318);
  if(k.standardRack())return new Vec3(0,FleetMountPose.center(k.round)-.5,-k.round.halfLength()*(k.round==FleetRound.MK62?1.25:1));
  return switch(k){
   case ESSM_CELL,SM6_CELL -> new Vec3(0,7.1,0);
   case ESSM_VLS,SM6_VLS -> new Vec3(-1.2+.8*(cell%4),7.1,cell<4?.78:-.78);
   case SM6_TUBE -> new Vec3(0,6.6,0);
   case MK62_RACK -> new Vec3(0,-.125,-1.1);
   case KH38MT_RACK -> new Vec3(0,Kh38Mount.CENTER_Y-.5,-Kh38Mount.HALF_LENGTH);
   case VLS -> throw new IllegalStateException("3S14 uses the shared loaded missile centre");
   case ONIKS_TUBE -> new Vec3(0,8.636,0);
   case ONIKS_TWIN -> new Vec3(cell==0?-.65:.65,9.026,0);
   case SPIKE_BOX -> new Vec3(0,-.3205886,-.95);
   case SPIKE_TWIN -> new Vec3(cell==0?-.192:.192,-.1685161,-.95);
   case HARPOON_RACK -> new Vec3(0,-.125,-2.375);
   default -> throw new IllegalArgumentException("Unknown launcher "+k);
   case TERMIT_RACK,TERMIT_BOX -> new Vec3(0,2.153,-3.209);
  };
 }
 public static Vec3 rotate(Vec3 v,Direction f){return switch(f){case SOUTH->new Vec3(-v.x,v.y,-v.z);case EAST->new Vec3(-v.z,v.y,v.x);case WEST->new Vec3(v.z,v.y,-v.x);default->v;};}
}
