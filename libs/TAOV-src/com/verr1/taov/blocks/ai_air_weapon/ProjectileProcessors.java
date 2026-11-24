package com.verr1.taov.blocks.ai_air_weapon;

import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.AbstractDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.FuzedDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractBouncingProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.racked_torpedo.RackedTorpedoProjectile;
import net.minecraft.world.item.ItemStack;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;

public class ProjectileProcessors {
   public static final ProjectileProcessor<AbstractRackedRocketProjectile> ROCKET_HANDLER = (context, projectile) -> {
      base(context, projectile);
      fuzedRacked(context, projectile);
      return projectile;
   };
   public static final ProjectileProcessor<FuzedRackedProjectile> FUZED_RACKED = (context, projectile) -> {
      base(context, projectile);
      fuzedRacked(context, projectile);
      return projectile;
   };
   public static final ProjectileProcessor<RackedTorpedoProjectile> TORPEDO = (context, projectile) -> {
      base(context, projectile);
      torpedo(context, projectile);
      return projectile;
   };
   public static final ProjectileProcessor<AbstractAutocannonProjectile> AA_HANDLER = (context, projectile) -> {
      base(context, projectile);
      aa(context, projectile);
      return projectile;
   };
   public static final ProjectileProcessor<AbstractBouncingProjectile> BOUNCER = (context, projectile) -> {
      base(context, projectile);
      bouncer(context, projectile);
      return projectile;
   };
   public static final ProjectileProcessor<AbstractBigCannonProjectile> BIG = (context, projectile) -> {
      base(context, projectile);
      fuzed(context, projectile);
      return projectile;
   };
   public static final ProjectileProcessor<AbstractDualCannonProjectile> DUAL = (context, projectile) -> {
      base(context, projectile);
      dual(context, projectile);
      return projectile;
   };

   public static void base(AIWeaponBlockEntity context, AbstractCannonProjectile cannonProjectile) {
      cannonProjectile.m_20242_(context.noGravity());
   }

   public static void fuzedRacked(AIWeaponBlockEntity context, FuzedRackedProjectile cannonProjectile) {
      cannonProjectile.setFuze(context.getFuze());
      cannonProjectile.setTracer(context.getTracer());
      cannonProjectile.setLifetime(context.lifeTime());
   }

   public static void torpedo(AIWeaponBlockEntity context, RackedTorpedoProjectile cannonProjectile) {
      cannonProjectile.setFuze(context.getFuze());
      cannonProjectile.setTracer(context.getTracer());
      cannonProjectile.setLifetime(context.lifeTime());
   }

   public static void bouncer(AIWeaponBlockEntity context, AbstractBouncingProjectile cannonProjectile) {
      cannonProjectile.setFuze(context.getFuze());
      cannonProjectile.setTracer(context.getTracer());
      cannonProjectile.setLifetime(context.lifeTime());
   }

   public static void fuzed(AIWeaponBlockEntity context, AbstractBigCannonProjectile cannonProjectile) {
      cannonProjectile.setTracer(context.getTracer());
      if (cannonProjectile instanceof FuzedBigCannonProjectile fz) {
         fz.setFuze(context.getFuze());
      }
   }

   public static void dual(AIWeaponBlockEntity context, AbstractDualCannonProjectile cannonProjectile) {
      cannonProjectile.setTracer(context.getTracer());
      cannonProjectile.setLifetime(context.lifeTime());
      if (cannonProjectile instanceof FuzedDualCannonProjectile fz) {
         fz.setFuze(context.getFuze());
      }
   }

   public static void aa(AIWeaponBlockEntity context, AbstractAutocannonProjectile cannonProjectile) {
      if (cannonProjectile instanceof FlakAutocannonProjectile flak) {
         flak.setFuze(context.getFuze());
      }

      cannonProjectile.setTracer(context.getTracer() != ItemStack.f_41583_);
      cannonProjectile.setLifetime(context.lifeTime());
   }
}
