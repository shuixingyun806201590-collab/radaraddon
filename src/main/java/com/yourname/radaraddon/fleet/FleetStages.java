package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.flight.MunitionKinematics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;

/** Cosmetic separation only. Missile motion remains owned by the existing flight kernel. */
public final class FleetStages {
 private FleetStages(){}
 public static void headDebrisExhaust(FleetCapEntity e){
  if(e.style()!=4||e.tickCount>8||e.tickCount%2!=0||e.onGround()||!(e.level() instanceof ServerLevel level))return;
  double yaw=Math.toRadians(e.getYRot());Vec3 side=new Vec3(Math.cos(yaw),0,-Math.sin(yaw));
  for(var player:level.players())if(player.distanceToSqr(e)<=256*256)
   for(int sign:new int[]{-1,1})for(int i=0;i<3;i++){
    Vec3 p=e.position().add(side.scale(sign*(.4+.2*i)));
    level.sendParticles(player,ParticleTypes.FLAME,true,p.x,p.y,p.z,1,.03,.03,.03,.01);
    level.sendParticles(player,ParticleTypes.CLOUD,true,p.x,p.y,p.z,1,.08,.08,.08,.02);
   }
 }
 public static void tick(FleetCruisemissileEntity e){
  if(!(e.level() instanceof ServerLevel level))return;
  var n=e.getPersistentData();boolean vertical=n.getBoolean("FleetVerticalLaunch");
  double pitch=Math.toRadians(e.getXRot()),yaw=Math.toRadians(e.getYRot());
  Vec3 forward=MunitionKinematics.toWorldDir(e,new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch))).normalize();
  Vec3 up=MunitionKinematics.toWorldDir(e,new Vec3(-Math.sin(yaw)*Math.sin(pitch),Math.cos(pitch),-Math.cos(yaw)*Math.sin(pitch))).normalize();
  Vec3 pos=MunitionKinematics.worldPos(e);
  int stage=FleetStageRules.due(e.round(),e.flightAge(),vertical,e.detached());
  if(stage!=0){
   FleetCapEntity debris=FleetRegistry.CAP.get().create(level);
   if(debris!=null){
    Vec3 origin=stage==FleetStageRules.HEAD?pos.add(forward.scale(4.15)):pos.subtract(forward.scale(.8)).subtract(up.scale(.6));
    Vec3 kick=stage==FleetStageRules.HEAD?forward.scale(.4).add(up.scale(.28)):forward.scale(-.15).subtract(up.scale(.18));
    debris.setupDebris(stage==FleetStageRules.HEAD?4:3,origin,MunitionKinematics.worldDelta(e).add(kick),forward);
    if(level.addFreshEntity(debris)){
     e.detach(stage);level.playSound(null,origin.x,origin.y,origin.z,net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN,net.minecraft.sounds.SoundSource.NEUTRAL,1.2f,.7f);
    }
   }
  }
  int jet=e.round()==FleetRound.ONIKS?FleetStageRules.jet(e.flightAge(),vertical,e.detached()):0;
  if(jet==0||e.tickCount%2!=0)return;
  Vec3 desired=new Vec3(n.getDouble("FleetCommandX"),n.getDouble("FleetCommandY"),n.getDouble("FleetCommandZ"));
  if(desired.lengthSqr()<1e-8)desired=new Vec3(n.getDouble("FleetCourseX"),n.getDouble("FleetCourseY"),n.getDouble("FleetCourseZ"));
  Vec3 lateral=desired.subtract(forward.scale(desired.dot(forward)));
  if(lateral.lengthSqr()<1e-8)lateral=up;
  Vec3 exhaust=lateral.normalize().scale(-jet),head=pos.add(forward.scale(4.15));
  for(var player:level.players())if(player.distanceToSqr(head)<=256*256){
   for(int i=0;i<5;i++){
    Vec3 p=head.add(exhaust.scale(.36+i*.23));
    level.sendParticles(player,ParticleTypes.FLAME,true,p.x,p.y,p.z,1,.035,.035,.035,.01);
    level.sendParticles(player,ParticleTypes.CLOUD,true,p.x,p.y,p.z,1,.1,.1,.1,.025);
   }
  }
 }
}
