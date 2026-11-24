package com.verr1.taov.blocks.ai_air_weapon;

import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.AbstractDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractBouncingProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.racked_torpedo.RackedTorpedoProjectile;
import java.util.Arrays;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

public enum WeaponGroup {
   ROCKET(ProjectileProcessor.wrap(AbstractRackedRocketProjectile.class, ProjectileProcessors.ROCKET_HANDLER)),
   AUTOCANNON(ProjectileProcessor.wrap(AbstractAutocannonProjectile.class, ProjectileProcessors.AA_HANDLER)),
   BOMB(ProjectileProcessor.wrap(FuzedRackedProjectile.class, ProjectileProcessors.FUZED_RACKED)),
   TORPEDO(ProjectileProcessor.wrap(RackedTorpedoProjectile.class, ProjectileProcessors.TORPEDO)),
   BOUNCER(ProjectileProcessor.wrap(AbstractBouncingProjectile.class, ProjectileProcessors.BOUNCER)),
   CANNON(ProjectileProcessor.wrap(AbstractBigCannonProjectile.class, ProjectileProcessors.BIG)),
   DUAL_CANNON(ProjectileProcessor.wrap(AbstractDualCannonProjectile.class, ProjectileProcessors.DUAL));

   private final ProjectileProcessor.GenericProcessor processor;

   private WeaponGroup(ProjectileProcessor.GenericProcessor processor) {
      this.processor = processor;
   }

   public ProjectileProcessor.GenericProcessor processor() {
      return this.processor;
   }

   public AIWeaponEnum[] members() {
      return Arrays.stream(AIWeaponEnum.values()).filter(aiw -> aiw.group() == this).toArray(AIWeaponEnum[]::new);
   }

   private static AIWeaponEnum[] of(AIWeaponEnum... members) {
      return members;
   }

   public static void register() {
   }
}
