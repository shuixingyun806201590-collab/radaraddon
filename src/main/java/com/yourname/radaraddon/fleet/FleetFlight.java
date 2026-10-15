package com.yourname.radaraddon.fleet;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.munition.MissileBurnout;

/** Untargeted launch autopilot. Guidance retains steering ownership; FlightPublisher remains the sole integrator. */
public final class FleetFlight {
 private FleetFlight(){}
 public static void course(Entity e,Vec3 d){if(d.lengthSqr()>1e-8){d=d.normalize();var n=e.getPersistentData();n.putDouble("FleetCourseX",d.x);n.putDouble("FleetCourseY",d.y);n.putDouble("FleetCourseZ",d.z);}}
 public static void initialize(Entity e,Vec3 dir){
  var n=e.getPersistentData();if(!n.contains("FleetVerticalLaunch"))n.putBoolean("FleetVerticalLaunch",dir.y>.8);
  if(!n.contains("FleetCourseX"))course(e,dir);
 }
 public static void hold(Entity e){
  if(com.yourname.radaraddon.guidance.SeekerGLimit.overshot(e)
     ||com.yourname.radaraddon.guidance.SurfacePassGate.missed(e)){FlightPublisher.hold(e);return;}
  if(!MissileBurnout.engineOn(e)||MissileBurnout.inWetAscent(e)) {FlightPublisher.hold(e);return;}
  var n=e.getPersistentData();
  Vec3 axis=com.yourname.radaraddon.AamDropSafe.getLaunchDir(e);
  if(axis==null)axis=e.getDeltaMovement().normalize();
  Vec3 course=n.contains("FleetCourseX")?new Vec3(n.getDouble("FleetCourseX"),n.getDouble("FleetCourseY"),n.getDouble("FleetCourseZ")):axis;
  // Hold the launch course rather than chasing the continually gravity-deflected velocity.
  // Vertical tubes clear the mouth first, then pitch towards the rack heading over two seconds.
  int age=e instanceof FleetCruisemissileEntity f?f.flightAge():((SpikeTvguidedEntity)e).flightAge();
  Vec3 velocity=MunitionKinematics.worldDelta(e);
  double[] command=FleetLaunchCourse.direction(age,false,axis.x,axis.y,axis.z,course.x,course.y,course.z,velocity.y);
  Vec3 desired=new Vec3(command[0],command[1],command[2]);
  FlightPublisher.steer(e,desired,FleetRound.of(e).profile(),false,1e9);
 }
 public static Vec3 departureDirection(Entity e,Vec3 desired){
  var n=e.getPersistentData();
  if(!n.getBoolean("FleetVerticalLaunch")||!MissileBurnout.engineOn(e))return desired;
  Vec3 axis=com.yourname.radaraddon.AamDropSafe.getLaunchDir(e);if(axis==null)return desired;
  int age=e instanceof FleetCruisemissileEntity f?f.flightAge():((SpikeTvguidedEntity)e).flightAge();
  double[] d=FleetLaunchCourse.departure(age,axis.x,axis.y,axis.z,desired.x,desired.y,desired.z);
  return new Vec3(d[0],d[1],d[2]);
 }
 public static void clientPose(Entity e,float previousYaw,float previousPitch){
  // AbstractArrow reverses its yaw during noPhysics launch clearance. Models must keep the nose forward.
  Vec3 v=e.getDeltaMovement();if(v.lengthSqr()<1e-8)return;
  e.setYRot(previousYaw);e.setXRot(previousPitch);
  com.yourname.radaraddon.BreadMissileVsSafety.alignLookToDir(e,v,false);
  e.yRotO=previousYaw;e.xRotO=previousPitch;
 }
}
