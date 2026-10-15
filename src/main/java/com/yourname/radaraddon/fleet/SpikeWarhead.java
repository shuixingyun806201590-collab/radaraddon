package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.destruction.*;
import com.yourname.radaraddon.munitions.AiCombatMass;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import com.yourname.radaraddon.vs2.VsPhysics;

/** Compact gameplay blast shared by direct impact and radar proximity. */
public final class SpikeWarhead {
 public static final float POWER=FleetRound.SPIKE.power;
 private SpikeWarhead(){}
 public static void explode(Entity e,Vec3 hit){
  if(!(e.level() instanceof ServerLevel level)||!BreadMissileVsSafety.isArmed(e))return;
  Vec3 at=BlastWorldPoint.worldOrNull(level,hit);
  if(!WeaponDestruction.beginTerminal(e,at,POWER))return;
  if(WeaponDestruction.withEntityDamage(level,e,at.x,at.y,at.z,POWER)){
   for(Object ship:WeaponDestructionService.shipCandidates(level,new AABB(at,at).inflate(POWER*2))){
    long id=VsPhysics.shipId(ship);AABB box=VsPhysics.worldBounds(ship);
    if(box==null||!AiCombatMass.isTaovAi(id))continue;
    Vec3 nearest=new Vec3(Math.max(box.minX,Math.min(at.x,box.maxX)),Math.max(box.minY,Math.min(at.y,box.maxY)),Math.max(box.minZ,Math.min(at.z,box.maxZ)));
    if(nearest.distanceTo(at)<=POWER*2)AiCombatMass.onBurst(level,at.x,at.y,at.z,POWER,e,id);
   }
  }
  MissileChaseChunkSupport.notifyDestroyed(level,e.getId());e.discard();
 }
}
