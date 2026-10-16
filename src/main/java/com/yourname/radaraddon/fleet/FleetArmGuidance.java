package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.guidance.ArmSeeker;
import net.minecraft.world.entity.Entity;

/** Reuses the existing emitter seeker/contract; a normal radar track is only a preference. */
public final class FleetArmGuidance {
 private FleetArmGuidance(){}
 public static void prepare(Entity e){
  if(AntiRadiationHelper.isArm(e))return;
  var n=e.getPersistentData();long target=n.getLong("target_ship");
  if(target!=0)n.putLong(ArmSeeker.NBT_PREFER_SHIP,target);
  com.yourname.radaraddon.MissileGuidanceSystem.releaseToBreadGps(e);
  for(String key:new String[]{"target_ship","ai_target_ship","radaraddon_guided","radaraddon_owns_steering",
    "radaraddon_contract","target_x","target_y","target_z","x_target","y_target","z_target","坐标模式"})n.remove(key);
 }
 public static void beforeTick(FleetCruisemissileEntity e){
  prepare(e);
  e.getPersistentData().putDouble("fadongji1",e.flightAge());
  if(e.flightAge()>=6&&e.flightAge()%4==2)ArmSeeker.tryAutonomousAcquire(e);
 }
}
