package com.yourname.radaraddon.fleet;

import net.minecraft.world.phys.Vec3;

/** Closed authored bounds mapped to the existing occupied cells; single tubes retain their scale. */
public record FleetVisualFit(float x,float y,float z,double tx,double ty,double tz) {
 public static final FleetVisualFit IDENTITY=new FleetVisualFit(1,1,1,0,0,0);
 private static final FleetVisualFit MK41=centered(5/3.45625f,8/7.665625f,3/2.59625f);
 private static final FleetVisualFit VLS=new FleetVisualFit(4/3.76f,10/9.58f,2/1.97f,0,8.9*(10/9.58)-9,0);
 private static final FleetVisualFit TWIN=new FleetVisualFit(3/2.62f,10/9.526f,3/1.55f,.5*(1-3/2.62),0,-1+.4*(3/1.55));
 public static FleetVisualFit of(FleetLauncherKind k){
  return switch(k){
   case ESSM_VLS,SM6_VLS -> MK41;
   case VLS -> VLS;
   case ONIKS_TWIN -> TWIN;
   default -> IDENTITY;
  };
 }
 private static FleetVisualFit centered(float x,float y,float z){return new FleetVisualFit(x,y,z,.5*(1-x),0,.5*(1-z));}
 public Vec3 point(Vec3 p){return new Vec3(p.x*x+tx,p.y*y+ty,p.z*z+tz);}
 /** Launch offsets are relative to block centre; render transforms are relative to its corner. */
 public Vec3 offset(Vec3 p){return point(p.add(.5,.5,.5)).subtract(.5,.5,.5);}
}
