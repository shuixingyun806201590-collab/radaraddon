package com.verr1.taov.experimental_ai.weapon.projectile;

import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.AbstractDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.FuzedDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractBouncingProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.racked_torpedo.RackedTorpedoProjectile;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import net.minecraft.world.item.ItemStack;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;

public final class AirProjectileProcessors {
   public static final AirProjectileProcessor<AbstractRackedRocketProjectile> ROCKET_HANDLER = (context, projectile) -> {
      base(context, projectile);
      fuzedRacked(context, projectile);
      return projectile;
   };
   public static final AirProjectileProcessor<FuzedRackedProjectile> FUZED_RACKED = (context, projectile) -> {
      base(context, projectile);
      fuzedRacked(context, projectile);
      return projectile;
   };
   public static final AirProjectileProcessor<RackedTorpedoProjectile> TORPEDO = (context, projectile) -> {
      base(context, projectile);
      torpedo(context, projectile);
      return projectile;
   };
   public static final AirProjectileProcessor<AbstractAutocannonProjectile> AUTOCANNON = (context, projectile) -> {
      base(context, projectile);
      autocannon(context, projectile);
      return projectile;
   };
   public static final AirProjectileProcessor<AbstractBouncingProjectile> BOUNCER = (context, projectile) -> {
      base(context, projectile);
      bouncer(context, projectile);
      return projectile;
   };
   public static final AirProjectileProcessor<AbstractBigCannonProjectile> BIG_CANNON = (context, projectile) -> {
      base(context, projectile);
      bigCannon(context, projectile);
      return projectile;
   };
   public static final AirProjectileProcessor<AbstractDualCannonProjectile> DUAL_CANNON = (context, projectile) -> {
      base(context, projectile);
      dualCannon(context, projectile);
      return projectile;
   };

   private AirProjectileProcessors() {
   }

   public static void base(AirWeaponMountContext context, AbstractCannonProjectile projectile) {
      projectile.m_20242_(context.config().noGravity());
   }

   public static void fuzedRacked(AirWeaponMountContext context, FuzedRackedProjectile projectile) {
      projectile.setFuze(copy(context.config().fuzeItem()));
      projectile.setTracer(copy(context.config().tracerItem()));
      projectile.setLifetime(context.config().lifeTime());
   }

   public static void torpedo(AirWeaponMountContext context, RackedTorpedoProjectile projectile) {
      projectile.setFuze(copy(context.config().fuzeItem()));
      projectile.setTracer(copy(context.config().tracerItem()));
      projectile.setLifetime(context.config().lifeTime());
   }

   public static void bouncer(AirWeaponMountContext context, AbstractBouncingProjectile projectile) {
      projectile.setFuze(copy(context.config().fuzeItem()));
      projectile.setTracer(copy(context.config().tracerItem()));
      projectile.setLifetime(context.config().lifeTime());
   }

   public static void bigCannon(AirWeaponMountContext context, AbstractBigCannonProjectile projectile) {
      projectile.setTracer(copy(context.config().tracerItem()));
      if (projectile instanceof FuzedBigCannonProjectile fuzed) {
         fuzed.setFuze(copy(context.config().fuzeItem()));
      }
   }

   public static void dualCannon(AirWeaponMountContext context, AbstractDualCannonProjectile projectile) {
      projectile.setTracer(copy(context.config().tracerItem()));
      projectile.setLifetime(context.config().lifeTime());
      if (projectile instanceof FuzedDualCannonProjectile fuzed) {
         fuzed.setFuze(copy(context.config().fuzeItem()));
      }
   }

   public static void autocannon(AirWeaponMountContext context, AbstractAutocannonProjectile projectile) {
      if (projectile instanceof FlakAutocannonProjectile flak) {
         flak.setFuze(copy(context.config().fuzeItem()));
      }

      projectile.setTracer(!context.config().tracerItem().m_41619_());
      projectile.setLifetime(context.config().lifeTime());
   }

   private static ItemStack copy(ItemStack stack) {
      return stack == null ? ItemStack.f_41583_ : stack.m_41777_();
   }
}
