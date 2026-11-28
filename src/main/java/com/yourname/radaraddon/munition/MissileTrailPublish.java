package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.fleet.*;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.munition.runtime.net.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Read-only exhaust samples from the existing index; no flight changes, tickets or proxy entities. */
public final class MissileTrailPublish {
 /** Trail send radius (blocks; user 10-25: 2000 -> 5000 m); the client draws to MissileTrailStyle.VIEW. */
 public static final double VIEW=5000;
 private MissileTrailPublish(){}
 public static void tick(ServerLevel level){
  if(level==null||!VsPhysics.isLiveLevel(level)||level.getGameTime()%2!=0||level.players().isEmpty())return;
  Map<UUID,MunitionTrailHint> samples=new HashMap<>();Set<UUID> rejected=new HashSet<>();
  for(var player:level.players()){
   Vec3 eye=player.position();var nearby=ActiveMissileIndex.query(level,eye,VIEW);
   nearby.sort(Comparator.comparingDouble((ActiveMissileSnap s)->s.pos().distanceToSqr(eye)).thenComparing(ActiveMissileSnap::id));
   List<MunitionTrailHint> hints=new ArrayList<>();
   for(var snap:nearby){
    if(hints.size()>=MunitionTrailPacket.MAX)break;
    if(rejected.contains(snap.id()))continue;
    var hint=samples.get(snap.id());
    if(hint==null){
     Entity e=ActiveMissileIndex.resolve(level,snap.id());
     if(!missile(e)){rejected.add(snap.id());continue;}
     Vec3 p=exhaustPoint(e);
     hint=new MunitionTrailHint(e.getUUID(),p.x,p.y,p.z,MissileBurnout.exhaustVisible(e));
     if(!hint.valid()){rejected.add(snap.id());continue;}
     samples.put(snap.id(),hint);
    }
    if(eye.distanceToSqr(hint.x(),hint.y(),hint.z())<=VIEW*VIEW)hints.add(hint);
   }
   if(!hints.isEmpty())MunitionNetwork.sendTrails(player,level,hints);
  }
 }
 private static Vec3 exhaustPoint(Entity e){
  return atNozzle(e,MunitionKinematics.worldPos(e));
 }
 /** Same model-space nozzle offset for published smoke samples and the displayed body. */
 public static Vec3 atNozzle(Entity e,Vec3 p){
  double length=nozzleLength(e);
  return length==0?p:atNozzle(e,p,length,e.getYRot(),e.getXRot());
 }
 public static double nozzleLength(Entity e){
  if(e instanceof FleetCruisemissileEntity f)return f.round()==FleetRound.SM6&&(f.detached()&FleetStageRules.BOOSTER)!=0?1.96:f.round().halfLength();
  return e instanceof SpikeTvguidedEntity?.85:0;
 }
 public static Vec3 atNozzle(Entity e,Vec3 p,double length,float yawDegrees,float pitchDegrees){
  double yaw=Math.toRadians(yawDegrees),pitch=Math.toRadians(pitchDegrees);
  Vec3 axis=MunitionKinematics.toWorldDir(e,new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch)));
  return p.subtract(axis.normalize().scale(length));
 }
 private static boolean missile(Entity e){
  if(e==null||!e.isAlive()||e.isRemoved())return false;
  if(e instanceof FleetCruisemissileEntity||e instanceof SpikeTvguidedEntity)return true;
  if(com.yourname.radaraddon.weaponecho.WeaponEchoTags.visible(e) && (MissileBurnout.applies(e)||MissileBurnout.waterApplies(e)))return true;
  String n=e.getClass().getSimpleName().toLowerCase(Locale.ROOT);
  if(n.contains("bomb")||n.contains("shell")||n.contains("shrapnel")||n.contains("countermeasure")||n.contains("rocketstanshe"))return false;
  return n.contains("missile")||n.contains("agm")||n.contains("cruise")||n.contains("ordinance")||n.contains("antitank");
 }
}
