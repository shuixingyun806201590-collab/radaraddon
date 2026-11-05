package com.yourname.radaraddon.fleet;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * ONX-1 (user 11-04 "ONIKS 目标点"): a fleet round's stored target point (target_x/y/z, "坐标模式") is only flown at when
 * it is a plausible world point. Probe 11-03: two rounds' point became (6, -64, 0) mid-flight and they flew 1094 ticks
 * towards the world origin, climbing to y=2466. A point at/below the world floor (min build height) is never a ship or a
 * surface target. Then the round keeps its last valid point (INS memory, same as a lost radar track); with none, it
 * drops coordinate mode and holds its launch course (FleetFlight.hold) until the existing envelope / burnout rules end it.
 * Pure decision + NBT bookkeeping; optional keys only, no NBT structure change.
 */
public final class FleetAimPoint {
 public static final String COORD="坐标模式";
 public static final String LAST_X="radaraddon_fleet_aim_x",LAST_Y="radaraddon_fleet_aim_y",LAST_Z="radaraddon_fleet_aim_z",
  LAST_OK="radaraddon_fleet_aim_ok",RESETS="radaraddon_fleet_aim_resets";
 /** A target this close above the floor is the floor itself (bedrock layer centre = floor + 0.5). Superflat ground (floor+3) stays valid. */
 public static final double FLOOR_MARGIN=1.0;
 public static final int KEEP=0,RESTORE=1,DROP=2,IDLE=3;
 private FleetAimPoint(){}

 public static boolean plausible(double x,double y,double z,double minBuildY){
  return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&y>minBuildY+FLOOR_MARGIN;
 }
 /** KEEP = fly it (and remember it), RESTORE = put back the last valid point, DROP = leave coordinate mode, IDLE = nothing stored. */
 public static int decide(boolean coordMode,boolean hasPoint,double x,double y,double z,double minBuildY,boolean haveLast){
  if(!coordMode||!hasPoint)return IDLE;
  if(plausible(x,y,z,minBuildY))return KEEP;
  return haveLast?RESTORE:DROP;
 }
 /** Server tick, before the bread trail reads the point. Returns the decision taken. */
 public static int guard(Entity e,double minBuildY){
  CompoundTag n=e.getPersistentData();
  boolean has=n.contains("target_x")&&n.contains("target_y")&&n.contains("target_z");
  double x=n.getDouble("target_x"),y=n.getDouble("target_y"),z=n.getDouble("target_z");
  boolean last=n.getBoolean(LAST_OK);
  int d=decide(n.getBoolean(COORD),has,x,y,z,minBuildY,last);
  if(d==KEEP){n.putDouble(LAST_X,x);n.putDouble(LAST_Y,y);n.putDouble(LAST_Z,z);n.putBoolean(LAST_OK,true);}
  else if(d==RESTORE){write(n,n.getDouble(LAST_X),n.getDouble(LAST_Y),n.getDouble(LAST_Z));note(e,n,x,y,z,"restore_last");}
  else if(d==DROP){n.putBoolean(COORD,false);note(e,n,x,y,z,"drop_coord");}
  return d;
 }
 static void write(CompoundTag n,double x,double y,double z){
  n.putDouble("target_x",x);n.putDouble("target_y",y);n.putDouble("target_z",z);
  n.putDouble("x_target",x);n.putDouble("y_target",y);n.putDouble("z_target",z);
 }
 private static void note(Entity e,CompoundTag n,double x,double y,double z,String what){
  int c=n.getInt(RESETS);n.putInt(RESETS,c+1);
  if(c==0||c%200==0)com.yourname.radaraddon.RadarAddonMod.LOGGER.warn(String.format(java.util.Locale.ROOT,
   "[fleet-aim] %s id=%d invalid target point (%.1f %.1f %.1f) ship=%d -> %s (count %d)",
   String.valueOf(FleetRound.of(e)),e.getId(),x,y,z,n.getLong("target_ship"),what,c+1));
 }
}
