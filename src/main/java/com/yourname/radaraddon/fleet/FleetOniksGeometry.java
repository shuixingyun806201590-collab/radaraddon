package com.yourname.radaraddon.fleet;

import net.minecraft.world.phys.Vec3;

/** Game-model dimensions shared by the loaded 3S14 round, spawn point and head effects. */
public final class FleetOniksGeometry {
 public static final double HEAD_CENTER=4.15,HEAD_TIP=4.43,PORT_RADIUS=.377;
 public static final double LID_GAP=.12;
 private FleetOniksGeometry(){}
 public static double cellX(int cell){return -1.38+.92*(cell%4);}
 public static double cellZ(int cell){return cell<4?-.465:.465;}
 public static double stowedDrop(){return (HEAD_TIP+LID_GAP)/FleetVisualFit.of(FleetLauncherKind.VLS).y();}
 /** Corner-relative centre. Housing scales, but the missile and clearance remain world-sized. */
 public static Vec3 vlsCenter(int cell){
  return FleetVisualFit.of(FleetLauncherKind.VLS).point(new Vec3(cellX(cell),.5,cellZ(cell)))
      .subtract(0,HEAD_TIP+LID_GAP,0);
 }
}
