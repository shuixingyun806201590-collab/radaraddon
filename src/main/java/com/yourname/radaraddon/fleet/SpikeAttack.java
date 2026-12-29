package com.yourname.radaraddon.fleet;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class SpikeAttack {
 private SpikeAttack(){}
 public static Vec3 aim(Entity e,Vec3 pos,Vec3 target){
  if(!(e instanceof SpikeTvguidedEntity || e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity))return target;
  boolean optical=e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity;
  var n=e.getPersistentData();double range=Math.hypot(target.x-pos.x,target.z-pos.z);
  if(!n.contains("FleetSpikeTopHeight"))n.putDouble("FleetSpikeTopHeight",SpikeAttackPath.height(range,optical));
  if(range<=SpikeAttackPath.diveEnd(optical))n.putBoolean("FleetSpikeDiving",true);
  double offset=n.getBoolean("FleetSpikeDiving")?0:SpikeAttackPath.offset(n.getDouble("FleetSpikeTopHeight"),range,optical);
  return target.add(0,offset,0);
 }
}
