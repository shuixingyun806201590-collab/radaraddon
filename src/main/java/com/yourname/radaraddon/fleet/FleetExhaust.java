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
  double tail=r==FleetRound.ONIKS?4.3:r==FleetRound.SPIKE?.85:r==FleetRound.TERMIT?2.6:2.375;
  Vec3 dir=MunitionKinematics.worldDelta(e).normalize();Vec3 p=MunitionKinematics.worldPos(e).subtract(dir.scale(tail));
  level.sendParticles(MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),p.x,p.y,p.z,1,0,0,0,0);
  level.sendParticles(MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),p.x,p.y,p.z,1,.1,.1,.1,.01);
 }
}
