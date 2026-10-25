package com.verr1.taov.experimental_ai.weapon.projectile;

import com.cainiao1053.cbcmoreshells.CBCMSEntityTypes;
import com.cainiao1053.cbcmoreshells.index.CBCMSMunitionPropertiesHandlers;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.AbstractDualCannonProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractBouncingProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.AbstractRackedRocketProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.racked_torpedo.RackedTorpedoProjectile;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;
import rbasamoyai.createbigcannons.index.CBCEntityTypes;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.config.EntityPropertiesTypeHandler;

public final class AirProjectileRecipes {
   public static final AirProjectileRecipe APHE_ROCKET = rackedRocket(
      "aphe_rocket", (EntityType<? extends AbstractRackedRocketProjectile>)CBCMSEntityTypes.APHE_ROCKET.get(), CBCMSMunitionPropertiesHandlers.RACKED_ROCKET
   );
   public static final AirProjectileRecipe HE_ROCKET = rackedRocket(
      "he_rocket", (EntityType<? extends AbstractRackedRocketProjectile>)CBCMSEntityTypes.HE_ROCKET.get(), CBCMSMunitionPropertiesHandlers.RACKED_ROCKET
   );
   public static final AirProjectileRecipe HE_BOMB = fuzedRacked(
      "he_bomb", (EntityType<? extends FuzedRackedProjectile>)CBCMSEntityTypes.HE_BOMB.get(), CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE
   );
   public static final AirProjectileRecipe APHE_BOMB = fuzedRacked(
      "aphe_bomb", (EntityType<? extends FuzedRackedProjectile>)CBCMSEntityTypes.APHE_BOMB.get(), CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE
   );
   public static final AirProjectileRecipe FLAK_AUTOCANNON = autocannon(
      "flak_autocannon",
      (EntityType<? extends AbstractAutocannonProjectile>)CBCEntityTypes.FLAK_AUTOCANNON.get(),
      CBCMunitionPropertiesHandlers.FLAK_AUTOCANNON
   );
   public static final AirProjectileRecipe AP_AUTOCANNON = autocannon(
      "ap_autocannon",
      (EntityType<? extends AbstractAutocannonProjectile>)CBCEntityTypes.AP_AUTOCANNON.get(),
      CBCMunitionPropertiesHandlers.INERT_AUTOCANNON_PROJECTILE
   );
   public static final AirProjectileRecipe TORPEDO = torpedo(
      "torpedo", (EntityType<? extends RackedTorpedoProjectile>)CBCMSEntityTypes.RACKED_TORPEDO.get(), CBCMSMunitionPropertiesHandlers.RACKED_TORPEDO
   );
   public static final AirProjectileRecipe HE_BOUNCER = bouncer(
      "he_bouncer",
      (EntityType<? extends AbstractBouncingProjectile>)CBCMSEntityTypes.HE_BOUNCING_BOMB.get(),
      CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE
   );
   public static final AirProjectileRecipe APHE_BOUNCER = bouncer(
      "aphe_bouncer",
      (EntityType<? extends AbstractBouncingProjectile>)CBCMSEntityTypes.APHE_BOUNCING_BOMB.get(),
      CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE
   );
   public static final AirProjectileRecipe AP_SHELL = bigCannon(
      "ap_shell",
      (EntityType<? extends AbstractBigCannonProjectile>)CBCEntityTypes.AP_SHELL.get(),
      CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
   );
   public static final AirProjectileRecipe HE_SHELL = bigCannon(
      "he_shell",
      (EntityType<? extends AbstractBigCannonProjectile>)CBCEntityTypes.HE_SHELL.get(),
      CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
   );
   public static final AirProjectileRecipe SOLID_SHOT = bigCannon(
      "solid_shot", (EntityType<? extends AbstractBigCannonProjectile>)CBCEntityTypes.SHOT.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
   );
   public static final AirProjectileRecipe AP_SHOT = bigCannon(
      "ap_shot", (EntityType<? extends AbstractBigCannonProjectile>)CBCEntityTypes.AP_SHOT.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
   );
   public static final AirProjectileRecipe EXTENDED_AP_SHOT = dualCannon(
      "extended_ap_shot",
      (EntityType<? extends AbstractDualCannonProjectile>)CBCMSEntityTypes.EXTENDED_AP_SHOT.get(),
      CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   public static final AirProjectileRecipe NORMAL_AP_SHELL = dualCannon(
      "normal_ap_shell",
      (EntityType<? extends AbstractDualCannonProjectile>)CBCMSEntityTypes.NORMAL_AP_SHELL.get(),
      CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   public static final AirProjectileRecipe NORMAL_AP_SHOT = dualCannon(
      "normal_ap_shot",
      (EntityType<? extends AbstractDualCannonProjectile>)CBCMSEntityTypes.NORMAL_AP_SHOT.get(),
      CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   public static final AirProjectileRecipe NORMAL_HE_SHELL = dualCannon(
      "normal_he_shell",
      (EntityType<? extends AbstractDualCannonProjectile>)CBCMSEntityTypes.NORMAL_HE_SHELL.get(),
      CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   public static final AirProjectileRecipe NORMAL_SAP_SHELL = dualCannon(
      "normal_sap_shell",
      (EntityType<? extends AbstractDualCannonProjectile>)CBCMSEntityTypes.NORMAL_SAP_SHELL.get(),
      CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );

   private AirProjectileRecipes() {
   }

   @NotNull
   private static AirProjectileRecipe rackedRocket(
      @NotNull String id, @NotNull EntityType<? extends AbstractRackedRocketProjectile> type, @NotNull EntityPropertiesTypeHandler<?> handler
   ) {
      return recipe(id, type, handler, AirProjectileProcessor.wrap(AbstractRackedRocketProjectile.class, AirProjectileProcessors.ROCKET_HANDLER));
   }

   @NotNull
   private static AirProjectileRecipe fuzedRacked(
      @NotNull String id, @NotNull EntityType<? extends FuzedRackedProjectile> type, @NotNull EntityPropertiesTypeHandler<?> handler
   ) {
      return recipe(id, type, handler, AirProjectileProcessor.wrap(FuzedRackedProjectile.class, AirProjectileProcessors.FUZED_RACKED));
   }

   @NotNull
   private static AirProjectileRecipe torpedo(
      @NotNull String id, @NotNull EntityType<? extends RackedTorpedoProjectile> type, @NotNull EntityPropertiesTypeHandler<?> handler
   ) {
      return recipe(id, type, handler, AirProjectileProcessor.wrap(RackedTorpedoProjectile.class, AirProjectileProcessors.TORPEDO));
   }

   @NotNull
   private static AirProjectileRecipe bouncer(
      @NotNull String id, @NotNull EntityType<? extends AbstractBouncingProjectile> type, @NotNull EntityPropertiesTypeHandler<?> handler
   ) {
      return recipe(id, type, handler, AirProjectileProcessor.wrap(AbstractBouncingProjectile.class, AirProjectileProcessors.BOUNCER));
   }

   @NotNull
   private static AirProjectileRecipe autocannon(
      @NotNull String id, @NotNull EntityType<? extends AbstractAutocannonProjectile> type, @NotNull EntityPropertiesTypeHandler<?> handler
   ) {
      return recipe(id, type, handler, AirProjectileProcessor.wrap(AbstractAutocannonProjectile.class, AirProjectileProcessors.AUTOCANNON));
   }

   @NotNull
   private static AirProjectileRecipe bigCannon(
      @NotNull String id, @NotNull EntityType<? extends AbstractBigCannonProjectile> type, @NotNull EntityPropertiesTypeHandler<?> handler
   ) {
      return recipe(id, type, handler, AirProjectileProcessor.wrap(AbstractBigCannonProjectile.class, AirProjectileProcessors.BIG_CANNON));
   }

   @NotNull
   private static AirProjectileRecipe dualCannon(
      @NotNull String id, @NotNull EntityType<? extends AbstractDualCannonProjectile> type, @NotNull EntityPropertiesTypeHandler<?> handler
   ) {
      return recipe(id, type, handler, AirProjectileProcessor.wrap(AbstractDualCannonProjectile.class, AirProjectileProcessors.DUAL_CANNON));
   }

   @NotNull
   private static <T extends Projectile> AirProjectileRecipe recipe(
      @NotNull String id,
      @NotNull EntityType<T> type,
      @NotNull EntityPropertiesTypeHandler<?> handler,
      @NotNull AirProjectileProcessor.GenericProcessor processor
   ) {
      return new EntityTypeAirProjectileRecipe(id, type, handler, processor);
   }
}
