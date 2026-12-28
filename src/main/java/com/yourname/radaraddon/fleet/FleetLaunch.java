package com.yourname.radaraddon.fleet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
public final class FleetLaunch {
 private FleetLaunch(){}
 public static Projectile create(ServerLevel l,FleetRound r){return switch(r){case AIR_MEDIUM_ANTISHIP->FleetRegistry.AIR_MEDIUM_ANTISHIP.get().create(l);case HARPOON->FleetRegistry.HARPOON.get().create(l);case SPIKE->FleetRegistry.SPIKE.get().create(l);case ONIKS->FleetRegistry.ONIKS.get().create(l);case TERMIT->FleetRegistry.TERMIT.get().create(l);case ESSM->FleetRegistry.ESSM.get().create(l);case SM6->FleetRegistry.SM6.get().create(l);case MK62->FleetRegistry.MK62.get().create(l);case KH38MT->FleetRegistry.KH38MT.get().create(l);case LD10->FleetRegistry.LD10.get().create(l);case KH58->FleetRegistry.KH58.get().create(l);case KH31P->FleetRegistry.KH31P.get().create(l);case AIM54->FleetRegistry.AIM54.get().create(l);case AIM260->FleetRegistry.AIM260.get().create(l);case R37M->FleetRegistry.R37M.get().create(l);case S400_40N6->FleetRegistry.S400_40N6.get().create(l);case S400_48N6->FleetRegistry.S400_48N6.get().create(l);case S400_9M96E2->FleetRegistry.S400_9M96E2.get().create(l);case PAC2->FleetRegistry.PAC2.get().create(l);case PAC3_MSE->FleetRegistry.PAC3_MSE.get().create(l);case KH35U->FleetRegistry.KH35U.get().create(l);case KH32->FleetRegistry.KH32.get().create(l);case VIKHR->FleetRegistry.VIKHR.get().create(l);case S25O->FleetRegistry.S25O.get().create(l);case SEA_SPARROW->com.yourname.radaraddon.antimissile.AmRegistry.SEA_SPARROW.get().create(l);};}
 public static boolean spawn(ServerLevel l,Projectile projectile,BlockPos rack,Vec3 p,Vec3 dir){
  if(projectile==null||dir.lengthSqr()<.5)return false;
  if(!com.yourname.radaraddon.bread.cannon.CrewRackGps.prepare(l,rack,projectile))return false;
  if(!com.yourname.radaraddon.crew.CrewArmLaunch.prepare(l,rack,projectile))return false;
  if(projectile instanceof NavalMineEntity mine){
   mine.setPos(p.add(0,-mine.bodyOffset(),0));mine.setDeltaMovement(dir.scale(.08).add(0,-.12,0));
   mine.setYRot((float)Math.toDegrees(Math.atan2(dir.x,dir.z)));mine.yRotO=mine.getYRot();
   com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContextAt(mine,rack);
   com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNowBallistic(mine);
   return com.yourname.radaraddon.bread.cannon.RackNativeFire.add(l,rack,mine);
  }
  if(!(projectile instanceof AbstractArrow arrow))return false;
  // ART-INT-1: anti-missile rounds leave the tube as the bread VLS interceptor does (its lock was set at request).
  if(arrow instanceof com.yourname.radaraddon.antimissile.SeaSparrowPortableantimissileEntity)return com.yourname.radaraddon.antimissile.AmLaunch.spawn(l,arrow,rack,p,dir);
  if(arrow instanceof S25RocketEntity){
   arrow.setPos(p);arrow.setSilent(true);arrow.pickup=AbstractArrow.Pickup.DISALLOWED;
   arrow.shoot(dir.x,dir.y,dir.z,(float)S25OPhysics.MUZZLE_SPEED,0);
   com.yourname.radaraddon.AamDropSafe.setLaunchDir(arrow,dir);
   com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContextAt(arrow,rack);
   com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNowBallistic(arrow);
   com.yourname.radaraddon.BreadMissileVsSafety.markLaunchNoclip(arrow);
   if(!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(l,rack,arrow))return false;
   com.yourname.radaraddon.AamDropSafe.flushLaunchDirSync(arrow);
   var sound=net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon:missile_launcher"));
   if(sound!=null)l.playSound(null,p.x,p.y,p.z,sound,net.minecraft.sounds.SoundSource.BLOCKS,2,.8f);
   return true;
  }
  FleetFlight.initialize(arrow,dir);
  if(FleetRound.of(arrow)!=null&&FleetRound.of(arrow).antiRadiation())com.yourname.radaraddon.guidance.ArmSeeker.storeSeekDir(arrow,dir);
  arrow.setPos(p);arrow.setSilent(true);arrow.pickup=AbstractArrow.Pickup.DISALLOWED;
  float releaseSpeed=arrow.getPersistentData().contains("SamReleaseSpeed")?arrow.getPersistentData().getFloat("SamReleaseSpeed"):.85f;
  arrow.shoot(dir.x,dir.y,dir.z,releaseSpeed,0);arrow.setNoGravity(true);
  com.yourname.radaraddon.AamDropSafe.setLaunchDir(arrow,dir);
  if(arrow.getPersistentData().getBoolean(com.yourname.radaraddon.AamDropSafe.NBT_COMBINED_RELEASE)){
   com.yourname.radaraddon.AamDropSafe.markFromCombinedRail(arrow,l,rack,dir);
  }else if(arrow instanceof FleetCruisemissileEntity f&&f.round().airDefense()){
   com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContextAt(arrow,rack);
   com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNow(arrow);
   com.yourname.radaraddon.BreadMissileVsSafety.markLaunchNoclip(arrow);
  }else RackVsLaunch.stampShipVelocityBeforeSpawn(arrow,l,rack);
  arrow.getPersistentData().putDouble("fadongji",com.yourname.radaraddon.BombDropSafe.CRUISE_MOTOR_TICKS);
  // The fixed IR round must own a fresh optical contract before any Join listener can see it.
  if(FleetRound.of(arrow)==FleetRound.KH38MT && (!com.yourname.radaraddon.eo.OpticalWeaponService.canLaunchInfrared(l,rack)
      || !com.yourname.radaraddon.eo.OpticalWeaponService.owns(arrow)
      || com.yourname.radaraddon.eo.OpticalWeaponService.flightContext(arrow)==null
      || com.yourname.radaraddon.eo.OpticalWeaponService.flightContext(arrow).mode()!=com.yourname.radaraddon.eo.WeaponSeekerMode.INFRARED))return false;
  if(FleetRound.of(arrow)==FleetRound.VIKHR&&!com.yourname.radaraddon.eo.OpticalWeaponService.bindVikhr(l,rack,arrow))return false;
  long ship=arrow.getPersistentData().getLong("target_ship");
  if(ship!=0 && com.yourname.radaraddon.combat.NavalTargets.reject(l,arrow,ship))return false;
  if(arrow.getPersistentData().getLong("CampaignSource")!=0){if(!com.yourname.radaraddon.campaign.CampaignBases.authorized(l,arrow))return false;boolean ok=com.yourname.radaraddon.campaign.CampaignCombat.adopt(l,arrow);if(ok){com.yourname.radaraddon.campaign.CampaignBases.confirmed(l,arrow);l.playSound(null,p.x,p.y,p.z,net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon","missile_launcher")),net.minecraft.sounds.SoundSource.BLOCKS,2,1);}return ok;}
  if(!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(l,rack,arrow))return false;
  // Join listeners may copy ordinary radar intent; emitter seekers must not keep its tracker.
  if(FleetRound.of(arrow)!=null&&FleetRound.of(arrow).antiRadiation())FleetArmGuidance.prepare(arrow);
  if(ship!=0&&!com.yourname.radaraddon.eo.OpticalWeaponService.owns(arrow))com.yourname.radaraddon.MissileGuidanceSystem.register(arrow,ship);
  com.yourname.radaraddon.AamDropSafe.flushLaunchDirSync(arrow);
  l.playSound(null,p.x,p.y,p.z,net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon","missile_launcher")),net.minecraft.sounds.SoundSource.BLOCKS,2,1);
  l.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,p.x,p.y,p.z,8,.25,.25,.25,.02);
  return true;
 }
}
