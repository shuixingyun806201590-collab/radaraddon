package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Bounded 10 Hz launch-side plume using the existing visible rocket/smoke atlases. */
public final class FleetStagePlume {
 private FleetStagePlume(){}
 public static void emit(ServerLevel level,Vec3 port,Vec3 direction,boolean residue){
  Vec3 axis=direction.normalize();
  int samples=residue?3:7;
  for(var player:level.players())if(FleetStageRules.visible(player.distanceToSqr(port))){
   for(int i=0;i<samples;i++){
    Vec3 at=port.add(axis.scale(.45+i*.5));
    // Seven overlapping puffs form a short cone, rather than isolated vanilla cloud dots.
    double spread=.05+i*.035;
    level.sendParticles(player,MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),true,
        at.x,at.y,at.z,1,spread,spread,spread,0);
    if(i<3)level.sendParticles(player,MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),true,
        at.x,at.y,at.z,1,0,0,0,0);
   }
  }
 }
}
