package com.yourname.radaraddon.fleet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
/** Bounded moving side jet, inheriting carrier velocity rather than leaving axial dots. */
public final class FleetStagePlume {
 private FleetStagePlume(){}
 public static void emit(ServerLevel level,Vec3 port,Vec3 direction,boolean residue){emit(level,port,direction,Vec3.ZERO,residue);}
 public static void emit(ServerLevel level,Vec3 port,Vec3 direction,Vec3 carrier,boolean residue){
  Vec3 axis=direction.normalize();if(axis.lengthSqr()<.5||!Double.isFinite(carrier.lengthSqr()))return;
  int samples=residue?3:7;
  for(var player:level.players())if(FleetStageRules.visible(player.distanceToSqr(port))){
   for(int i=0;i<samples;i++){
    Vec3 at=port.add(axis.scale(.10+i*.18));
    Vec3 velocity=carrier.add(axis.scale(residue?.25:.55+i*.025));
    // count=0 encodes an exact velocity in the vanilla particle packet.
    level.sendParticles(player,FleetRegistry.JET_SMOKE.get(),true,at.x,at.y,at.z,0,velocity.x,velocity.y,velocity.z,1);
    if(i<3)level.sendParticles(player,FleetRegistry.JET_FLAME.get(),true,at.x,at.y,at.z,0,velocity.x,velocity.y,velocity.z,1);
   }
  }
 }
}
