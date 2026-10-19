package com.yourname.radaraddon.fleet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraft.sounds.*;

/** Server-owned launch effects. Flight exhaust takes over with the real missile. */
public final class SamLaunchFx {
 private SamLaunchFx(){}
 public static void tick(ServerLevel level,FleetLauncherKind kind,int age,Vec3 nozzle,Vec3 direction){
  if(age==(kind.coldSam()?12:11)){
   level.playSound(null,nozzle.x,nozzle.y,nozzle.z,kind.coldSam()?SoundEvents.IRON_TRAPDOOR_OPEN:SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,1.5f,kind.coldSam()?.65f:1.4f);
   level.sendParticles(ParticleTypes.CLOUD,nozzle.x,nozzle.y,nozzle.z,12,.3,.15,.3,.08);
  }
  if(kind.coldSam()){
   if(age>=12&&age<24&&age%3==0)level.sendParticles(ParticleTypes.CLOUD,nozzle.x,nozzle.y,nozzle.z,3,.2,.2,.2,.02);
   return;
  }
  if(age<11||age%2!=0)return;
  Vec3 exhaust=nozzle.subtract(direction.scale(.3));
  Vec3 velocity=direction.scale(-.2);
  level.sendParticles(FleetRegistry.JET_FLAME.get(),exhaust.x,exhaust.y,exhaust.z,0,velocity.x,velocity.y,velocity.z,1);
  level.sendParticles(FleetRegistry.JET_SMOKE.get(),exhaust.x,exhaust.y,exhaust.z,0,velocity.x*.7,velocity.y*.7,velocity.z*.7,1);
 }
}
