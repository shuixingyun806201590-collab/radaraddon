package com.yourname.radaraddon.fleet;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
public final class FleetLaunch {
 private FleetLaunch(){}
 public static AbstractArrow create(ServerLevel l,FleetRound r){return switch(r){case HARPOON->FleetRegistry.HARPOON.get().create(l);case SPIKE->FleetRegistry.SPIKE.get().create(l);case ONIKS->FleetRegistry.ONIKS.get().create(l);case TERMIT->FleetRegistry.TERMIT.get().create(l);case ESSM->FleetRegistry.ESSM.get().create(l);case SM6->FleetRegistry.SM6.get().create(l);case MK62->FleetRegistry.MK62.get().create(l);case KH38MT->FleetRegistry.KH38MT.get().create(l);};}
 public static boolean spawn(ServerLevel l,AbstractArrow arrow,BlockPos rack,Vec3 p,Vec3 dir){
  if(arrow==null||dir.lengthSqr()<.5)return false;
  if(arrow instanceof NavalMineEntity mine){
   mine.setPos(p);mine.setDeltaMovement(dir.scale(.08).add(0,-.12,0));
   mine.pickup=AbstractArrow.Pickup.DISALLOWED;
   com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContextAt(mine,rack);
   com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNowBallistic(mine);
   return l.addFreshEntity(mine);
  }
  FleetFlight.initialize(arrow,dir);
  arrow.setPos(p);arrow.setSilent(true);arrow.pickup=AbstractArrow.Pickup.DISALLOWED;
  arrow.shoot(dir.x,dir.y,dir.z,.85f,0);arrow.setNoGravity(true);
  com.yourname.radaraddon.AamDropSafe.setLaunchDir(arrow,dir);
  if(arrow instanceof FleetCruisemissileEntity f&&f.round().airDefense()){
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
  long ship=arrow.getPersistentData().getLong("target_ship");
  if(!l.addFreshEntity(arrow))return false;
  if(ship!=0&&!com.yourname.radaraddon.eo.OpticalWeaponService.owns(arrow))com.yourname.radaraddon.MissileGuidanceSystem.register(arrow,ship);
  com.yourname.radaraddon.AamDropSafe.flushLaunchDirSync(arrow);
  l.playSound(null,p.x,p.y,p.z,net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon","missile_launcher")),net.minecraft.sounds.SoundSource.BLOCKS,2,1);
  l.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD,p.x,p.y,p.z,8,.25,.25,.25,.02);
  return true;
 }
}
