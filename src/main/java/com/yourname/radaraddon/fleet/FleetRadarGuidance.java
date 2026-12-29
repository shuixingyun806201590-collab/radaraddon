package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.*;
import com.yourname.radaraddon.flight.*;
import com.yourname.radaraddon.guidance.SeekerGLimit;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Radar fleet adapter. The shared missed-pass/contact rules still run before this method. */
public final class FleetRadarGuidance {
 private static final String ACQUIRED="FleetRadarCourseAcquired",SINCE="FleetRadarCourseSince";
 /** Course-acquisition window, ticks from the first guided tick (launch for a cued round, first emitter lock for
  *  an anti-radiation round that finds its emitter mid-flight; from launch it was judged missed before it looked). */
 static final int WINDOW=140;
 private FleetRadarGuidance(){}
 public static boolean acquiring(Entity e){
  return FleetRound.of(e)!=null&&!e.getPersistentData().getBoolean(ACQUIRED)&&guidedAge(e)<WINDOW;
 }
 private static int guidedAge(Entity e){
  var n=e.getPersistentData();
  if(!n.contains(SINCE)){var r=FleetRound.of(e);return r!=null&&r.antiRadiation()?0:age(e);}
  return age(e)-(int)n.getLong(SINCE);
 }
 private static int age(Entity e){return e instanceof FleetCruisemissileEntity f?f.flightAge():e instanceof SpikeTvguidedEntity s?s.flightAge():e.tickCount;}
 public static void continueCommand(Entity e){
  var n=e.getPersistentData();long elapsed=e.level().getGameTime()-n.getLong("FleetCommandAt");
  if(!n.contains("FleetCommandAt")||elapsed<0||elapsed>4||SeekerGLimit.overshot(e)
     ||com.yourname.radaraddon.guidance.SurfacePassGate.missed(e)
     ||n.getLong("FleetCommandTarget")!=targetId(e)){FlightPublisher.hold(e);return;}
  Vec3 dir=new Vec3(n.getDouble("FleetCommandX"),n.getDouble("FleetCommandY"),n.getDouble("FleetCommandZ"));
  FlightPublisher.steer(e,dir,FleetRound.of(e).profile(),n.getBoolean("FleetCommandTerminal"),n.getDouble("FleetCommandDistance"));
 }
 private static long targetId(Entity e){var n=e.getPersistentData();long id=n.getLong("target_ship");return id!=0?id:n.getLong("ai_target_ship");}
 public static void steer(Entity e,Vec3 target,Vec3 targetVelocity){
  Vec3 pos=MunitionKinematics.worldPos(e),velocity=MunitionKinematics.worldDelta(e),los=target.subtract(pos);
  Vec3 relative=velocity.subtract(targetVelocity.scale(1.0/20));
  if(FleetAimCommand.acquired(los.x,los.y,los.z,relative.x,relative.y,relative.z))e.getPersistentData().putBoolean(ACQUIRED,true);
  var data=e.getPersistentData();
  if(!data.contains(SINCE))data.putLong(SINCE,FleetRound.of(e).antiRadiation()?age(e):0);
  if(!data.getBoolean(ACQUIRED)&&guidedAge(e)>=WINDOW){SeekerGLimit.markOvershoot(e);FlightPublisher.hold(e);return;}
  double distance=los.length();boolean terminal=distance<120;
  var profile=FleetRound.of(e).profile();
  // Initial climb can have negative closing speed without having passed the target.
  // Use the existing game's intercept point instead of PN's opening/coast branch.
  Vec3 direction=direction(e,target,targetVelocity);
  double[] command=direction==null?null:new double[]{direction.x,direction.y,direction.z};
  if(command!=null){
   var n=e.getPersistentData();n.putLong("FleetCommandAt",e.level().getGameTime());
   n.putLong("FleetCommandTarget",targetId(e));
   n.putDouble("FleetCommandX",command[0]);n.putDouble("FleetCommandY",command[1]);n.putDouble("FleetCommandZ",command[2]);
   n.putBoolean("FleetCommandTerminal",terminal);n.putDouble("FleetCommandDistance",distance);
   FlightPublisher.steer(e,new Vec3(command[0],command[1],command[2]),profile,terminal,distance);
  }
 }
 public static Vec3 direction(Entity e,Vec3 target,Vec3 targetVelocity){
  Vec3 pos=MunitionKinematics.worldPos(e),velocity=MunitionKinematics.worldDelta(e);
  Vec3 aim=MissileGuidanceSystem.computeInterceptPoint(pos,Math.max(15,velocity.length()*20),target,targetVelocity);
  FleetRound round=FleetRound.of(e);
  if (round!=null && round.antiRadiation() && AntiRadiationHelper.isArm(e))
   aim=com.yourname.radaraddon.guidance.ArmLoft.aim(e,pos,aim,target,velocity.length());
  else aim=SpikeAttack.aim(e,pos,aim);
  Vec3 course=round!=null && round.airDefense()?aim.subtract(pos):FleetTerrainAvoidance.course(e,pos,aim,target,velocity.length());
  if(round==null && !(e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity))return null;
  var profile=round==null?MissileFlightProfiles.LMUR_305:round.profile();
  double g=MissileDynamics.availableG(e,profile,velocity.length(),pos.distanceTo(target)<120,SeekerGLimit.isAi(e));
  double[] command=FleetAimCommand.direction(course.x,course.y,course.z,g);
  return command==null?null:new Vec3(command[0],command[1],command[2]);
 }
}
