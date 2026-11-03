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
  if(!(e.level() instanceof ServerLevel level))return;
  if(!BreadMissileVsSafety.isArmed(e)){com.yourname.radaraddon.destruction.TerminalDiag.declined(e,"spike_unarmed:"+BreadMissileVsSafety.unarmedReason(e),hit);return;}
  Vec3 at=BlastWorldPoint.worldOrNull(level,hit);
  if(!WeaponDestruction.beginTerminal(e,at,POWER))return;
  if(WeaponDestruction.withEntityDamage(level,e,at.x,at.y,at.z,POWER)){
   // The little bomb's presentation only: never call its damage procedure.
   com.yourname.radaraddon.munitions.WeaponSpectacle.broadcast(level,at.x,at.y,at.z,
       com.yourname.radaraddon.munitions.WeaponSpectacle.SMALL,POWER);
   for(String sound:new String[]{"new_little_bomb_explode","explode_far_sound"}){
    var event=net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon",sound));
    if(event!=null)level.playSound(null,at.x,at.y,at.z,event,net.minecraft.sounds.SoundSource.NEUTRAL,
       sound.equals("new_little_bomb_explode")?12:32,sound.equals("new_little_bomb_explode")?.9f:.85f);
   }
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
