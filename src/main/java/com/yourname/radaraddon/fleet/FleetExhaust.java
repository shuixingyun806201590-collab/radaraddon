package com.yourname.radaraddon.fleet;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
/** Fixed tick-rate, nearby-only particles. Never execute commands or emit from a render loop. */
public final class FleetExhaust {
 private FleetExhaust(){}
 public static void tick(Entity e){
  if(!(e.level() instanceof ServerLevel level)||e.tickCount%2!=0||!com.yourname.radaraddon.munition.MissileBurnout.showExhaust(e))return;
  FleetRound r=FleetRound.of(e);if(r==null)return;
  double tail=r==FleetRound.SM6&&e instanceof FleetCruisemissileEntity m&&(m.detached()&FleetStageRules.BOOSTER)!=0?1.96:r.halfLength();
  double pitch=Math.toRadians(e.getXRot()),yaw=Math.toRadians(e.getYRot());
  Vec3 dir=new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));Vec3 p=MunitionKinematics.worldPos(e).subtract(dir.scale(tail));
  for(var player:level.players())if(player.distanceToSqr(p.x,p.y,p.z)<=256*256)level.sendParticles(player,MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),true,p.x,p.y,p.z,1,0,0,0,0);
  for(var player:level.players())if(player.distanceToSqr(p.x,p.y,p.z)<=256*256)level.sendParticles(player,MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),true,p.x,p.y,p.z,1,.1,.1,.1,.01);
 }
}
