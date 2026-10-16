package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Identical bounded crosshair selection on both sides; water does not hide submerged mines. */
public final class NavalMineTargeting {
 public static final double RANGE=32;
 private NavalMineTargeting(){}
 public static NavalMineEntity find(Player player){
  if(player==null||player.isSpectator()||!VsPhysics.isLiveLevel(player.level()))return null;
  Vec3 eye=player.getEyePosition(),end=eye.add(player.getLookAngle().scale(RANGE));
  NavalMineEntity best=null;double distance=RANGE*RANGE;
  for(var mine:player.level().getEntitiesOfClass(NavalMineEntity.class,new AABB(eye,end).inflate(1),e->e.isAlive())){
   AABB box=mine.getBoundingBox().inflate(.08);
   Vec3 hit=box.contains(eye)?eye:box.clip(eye,end).orElse(null);
   if(hit!=null&&eye.distanceToSqr(hit)<distance){distance=eye.distanceToSqr(hit);best=mine;}
  }
  if(best==null)return null;
  var obstruction=WorldShipRayClip.clip(player.level(),eye,end,0);
  if(obstruction!=null&&!obstruction.miss()&&eye.distanceToSqr(obstruction.location())+.01<distance)return null;
  return best;
 }
}
