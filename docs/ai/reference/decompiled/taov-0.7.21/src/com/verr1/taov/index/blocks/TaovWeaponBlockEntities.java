package com.verr1.taov.index.blocks;

import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_companion.CannonCompanionBlockEntity;
import com.verr1.taov.blocks.gun.ammo.GunAmmoBlockEntity;
import com.verr1.taov.blocks.gun.machine.MachineGunBlockEntity;
import com.verr1.taov.blocks.gun.single.GunBlockEntity;
import com.verr1.taov.blocks.radar.RadarBlockEntity;
import com.verr1.taov.blocks.radar_antenna.AntennaBlockEntity;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireDirectorBlockEntity;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireRackBlockEntity;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodBlockEntity;
import com.verr1.taov.blocks.rocket_rack.single.RocketRackBlockEntity;
import com.verr1.taov.blocks.rocket_rack.tau.TauRackBlockEntity;
import com.verr1.taov.foundation.client.renderer.AntennaRenderer;
import com.verr1.taov.foundation.client.renderer.GunRenderer;
import com.verr1.taov.foundation.client.renderer.HellFireRackRenderer;
import com.verr1.taov.foundation.client.renderer.MachineGunRenderer;
import com.verr1.taov.foundation.client.renderer.RocketPodRenderer;
import com.verr1.taov.foundation.client.renderer.RocketRackRenderer;
import com.verr1.taov.foundation.client.renderer.TauRackRenderer;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBlockEntity;

public class TaovWeaponBlockEntities {
   public static final BlockEntityEntry<RadarBlockEntity> RADAR = TaovMod.REGISTRATE
      .blockEntity("radar", RadarBlockEntity::new)
      .validBlock(TaovWeaponBlocks.RADAR)
      .register();
   public static final BlockEntityEntry<AntennaBlockEntity> ANTENNA = TaovMod.REGISTRATE
      .blockEntity("antenna", AntennaBlockEntity::new)
      .validBlock(TaovWeaponBlocks.ANTENNA)
      .renderer(() -> AntennaRenderer::new)
      .register();
   public static final BlockEntityEntry<RocketRackBlockEntity> ROCKET_RACK = TaovMod.REGISTRATE
      .blockEntity("rocket_rack", RocketRackBlockEntity::new)
      .renderer(() -> RocketRackRenderer::new)
      .validBlock(TaovWeaponBlocks.ROCKET_RACK)
      .register();
   public static final BlockEntityEntry<RocketPodBlockEntity> ROCKET_POD = TaovMod.REGISTRATE
      .blockEntity("rocket_pod", RocketPodBlockEntity::new)
      .renderer(() -> RocketPodRenderer::new)
      .validBlock(TaovWeaponBlocks.ROCKET_POD)
      .register();
   public static final BlockEntityEntry<TauRackBlockEntity> TAU = TaovMod.REGISTRATE
      .blockEntity("tau_rack", TauRackBlockEntity::new)
      .renderer(() -> TauRackRenderer::new)
      .validBlock(TaovWeaponBlocks.TAU)
      .register();
   public static final BlockEntityEntry<GunBlockEntity> GUN = TaovMod.REGISTRATE
      .blockEntity("gun", GunBlockEntity::new)
      .renderer(() -> GunRenderer::new)
      .validBlock(TaovWeaponBlocks.GUN)
      .register();
   public static final BlockEntityEntry<GunAmmoBlockEntity> GUN_AMMO = TaovMod.REGISTRATE
      .blockEntity("gun_ammo", GunAmmoBlockEntity::new)
      .validBlock(TaovWeaponBlocks.GUN_AMMO)
      .register();
   public static final BlockEntityEntry<MachineGunBlockEntity> MACHINE_GUN = TaovMod.REGISTRATE
      .blockEntity("machine_gun", MachineGunBlockEntity::new)
      .renderer(() -> MachineGunRenderer::new)
      .validBlock(TaovWeaponBlocks.MACHINE_GUN)
      .register();
   public static final BlockEntityEntry<FuzedBlockEntity> FUZED_BLOCK = TaovMod.REGISTRATE
      .blockEntity("taov_fuzed", FuzedBlockEntity::new)
      .validBlocks(new NonNullSupplier[]{TaovWeaponBlocks.TAU_MISSILE, TaovWeaponBlocks.HELL_FIRE_MISSILE})
      .register();
   public static final BlockEntityEntry<HellFireRackBlockEntity> HELL_FIRE = TaovMod.REGISTRATE
      .blockEntity("hell_fire_rack", HellFireRackBlockEntity::new)
      .renderer(() -> HellFireRackRenderer::new)
      .validBlock(TaovWeaponBlocks.HELL_FIRE)
      .register();
   public static final BlockEntityEntry<HellFireDirectorBlockEntity> HELL_FIRE_DIRECTOR = TaovMod.REGISTRATE
      .blockEntity("hell_fire_director", HellFireDirectorBlockEntity::new)
      .validBlock(TaovWeaponBlocks.HELL_FIRE_DIRECTOR)
      .register();
   public static final BlockEntityEntry<CannonCompanionBlockEntity> CANNON_COMPANION = TaovMod.REGISTRATE
      .blockEntity("cannon_companion", CannonCompanionBlockEntity::new)
      .validBlock(TaovWeaponBlocks.CANNON_COMPANION)
      .register();

   public static void register() {
   }
}
