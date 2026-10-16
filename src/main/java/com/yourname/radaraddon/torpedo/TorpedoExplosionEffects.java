package com.yourname.radaraddon.torpedo;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/** Shared torpedo/mine presentation only. Never performs damage or claims another terminal event. */
public final class TorpedoExplosionEffects {
 private TorpedoExplosionEffects(){}
 public static void particles(ServerLevel level,Vec3 at,boolean water,float size){
  float s=Mth.clamp(size,1,2),density=s*s;
  double range=220*s;
  for(var player:level.players()){
   if(player.distanceToSqr(at)>range*range)continue;
   level.sendParticles(player,MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get(),true,
       at.x,at.y,at.z,Math.round(5*density),.7*s,.5*s,.7*s,.08*s);
   level.sendParticles(player,MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get(),true,
       at.x,at.y,at.z,Math.round(8*density),s,.8*s,s,.1*s);
   if(water){
    level.sendParticles(player,ParticleTypes.BUBBLE,true,
        at.x,at.y,at.z,Math.round(18*density),1.4*s,s,1.4*s,.12*s);
    level.sendParticles(player,ParticleTypes.CLOUD,true,
        at.x,at.y+.6*s,at.z,Math.round(6*density),.8*s,.3*s,.8*s,.02*s);
   }
  }
 }
 public static void sound(ServerLevel level,Vec3 at,float scale){
  float s=Mth.clamp(scale,1,2);
  var near=ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon","bomb_explode_3"));
  var far=ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon","explode_far_sound4"));
  if(near!=null)level.playSound(null,at.x,at.y,at.z,near,SoundSource.NEUTRAL,14*s,
      Mth.nextFloat(level.random,.8f,1f)/(float)Math.sqrt(s));
  if(far!=null)level.playSound(null,at.x,at.y,at.z,far,SoundSource.NEUTRAL,28*s,
      Mth.nextFloat(level.random,.7f,1f)/(float)Math.sqrt(s));
 }
}
