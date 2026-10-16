package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.destruction.*;
import com.yourname.radaraddon.munitions.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;

/** One terminal event for the new naval ammunition. No secondary vanilla explosion. */
public final class NavalWarhead {
 private NavalWarhead(){}
 public static void explode(Entity source,Vec3 hit,float power){
  if(!(source.level() instanceof ServerLevel level))return;
  if(source instanceof FleetCruisemissileEntity&&!com.yourname.radaraddon.BreadMissileVsSafety.isArmed(source))return;
  Vec3 at=BlastWorldPoint.worldOrNull(level,hit);
  if(!WeaponDestruction.beginTerminal(source,at,power))return;
  if(WeaponDestruction.withEntityDamage(level,source,at.x,at.y,at.z,power)){
   if(source instanceof NavalMineEntity){
    var pos=net.minecraft.core.BlockPos.containing(at);
    boolean water=source.isInWater()||(level.hasChunkAt(pos)&&level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER));
    com.yourname.radaraddon.torpedo.TorpedoExplosionEffects.particles(level,at,water,1.6f);
    com.yourname.radaraddon.torpedo.TorpedoExplosionEffects.sound(level,at,1.35f);
   }else{
    WeaponSpectacle.broadcast(level,at.x,at.y,at.z,WeaponSpectacle.SMALL,power);
    level.playSound(null,at.x,at.y,at.z,net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
        net.minecraft.sounds.SoundSource.HOSTILE,4,.85f);
   }
   for(Object ship:WeaponDestructionService.shipCandidates(level,new AABB(at,at).inflate(power*2))){
    long id=VsPhysics.shipId(ship);AABB box=VsPhysics.worldBounds(ship);
    if(box==null||!AiCombatMass.isTaovAi(id))continue;
    Vec3 nearest=new Vec3(Math.max(box.minX,Math.min(at.x,box.maxX)),Math.max(box.minY,Math.min(at.y,box.maxY)),Math.max(box.minZ,Math.min(at.z,box.maxZ)));
    if(nearest.distanceToSqr(at)<=power*power*4)AiCombatMass.onBurst(level,at.x,at.y,at.z,power,source,id);
   }
  }
  com.yourname.radaraddon.MissileChaseChunkSupport.notifyDestroyed(level,source.getId());
  source.discard();
 }
}
