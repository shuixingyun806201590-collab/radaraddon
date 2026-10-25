package com.verr1.taov.experimental_ai.weapon.definition;

import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.family.AirWeaponFamily;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountDefaults;
import com.verr1.taov.experimental_ai.weapon.projectile.AirProjectileRecipe;
import com.verr1.taov.experimental_ai.weapon.projectile.AirProjectileRecipes;
import org.jetbrains.annotations.NotNull;

public final class AirWeaponDefinitions {
   private static final String DEFAULT_ID = "he_rocket";
   private static final AirWeaponDefinitionRegistry REGISTRY = createRegistry();

   private AirWeaponDefinitions() {
   }

   @NotNull
   public static AirWeaponDefinitionRegistry registry() {
      return REGISTRY;
   }

   @NotNull
   public static String defaultDefinitionId() {
      return "he_rocket";
   }

   @NotNull
   public static AirWeaponDefinition defaultDefinition() {
      return require("he_rocket");
   }

   @NotNull
   public static AirWeaponDefinition require(String id) {
      return REGISTRY.require(id);
   }

   @NotNull
   private static AirWeaponDefinitionRegistry createRegistry() {
      AirWeaponDefinitionRegistry registry = new AirWeaponDefinitionRegistry();
      register(registry, "aphe_rocket", "APHE Rocket", AirWeaponRole.ROCKET, AirWeaponFamily.RACKED_ROCKET, AirProjectileRecipes.APHE_ROCKET, "APHE_ROCKET");
      register(registry, "he_rocket", "HE Rocket", AirWeaponRole.ROCKET, AirWeaponFamily.RACKED_ROCKET, AirProjectileRecipes.HE_ROCKET, "HE_ROCKET");
      register(
         registry,
         "flak_autocannon",
         "Flak Autocannon",
         AirWeaponRole.AUTOCANNON,
         AirWeaponFamily.AUTOCANNON,
         AirProjectileRecipes.FLAK_AUTOCANNON,
         "FLAK_AUTOCANNON"
      );
      register(
         registry, "ap_autocannon", "AP Autocannon", AirWeaponRole.AUTOCANNON, AirWeaponFamily.AUTOCANNON, AirProjectileRecipes.AP_AUTOCANNON, "AP_AUTOCANNON"
      );
      register(registry, "aphe_bomb", "APHE Bomb", AirWeaponRole.BOMB, AirWeaponFamily.RACKED_BOMB, AirProjectileRecipes.APHE_BOMB, "APHE_BOMB");
      register(registry, "he_bomb", "HE Bomb", AirWeaponRole.BOMB, AirWeaponFamily.RACKED_BOMB, AirProjectileRecipes.HE_BOMB, "HE_BOMB");
      register(registry, "torpedo", "Torpedo", AirWeaponRole.TORPEDO, AirWeaponFamily.RACKED_TORPEDO, AirProjectileRecipes.TORPEDO, "TORPEDO");
      register(
         registry, "aphe_bouncer", "APHE Bouncer", AirWeaponRole.BOUNCER, AirWeaponFamily.BOUNCING_BOMB, AirProjectileRecipes.APHE_BOUNCER, "APHE_BOUNCER"
      );
      register(registry, "he_bouncer", "HE Bouncer", AirWeaponRole.BOUNCER, AirWeaponFamily.BOUNCING_BOMB, AirProjectileRecipes.HE_BOUNCER, "HE_BOUNCER");
      register(registry, "ap_shell", "AP Shell", AirWeaponRole.CANNON, AirWeaponFamily.BIG_CANNON, AirProjectileRecipes.AP_SHELL, "AP_SHELL");
      register(registry, "he_shell", "HE Shell", AirWeaponRole.CANNON, AirWeaponFamily.BIG_CANNON, AirProjectileRecipes.HE_SHELL, "HE_SHELL");
      register(registry, "solid_shot", "Solid Shot", AirWeaponRole.CANNON, AirWeaponFamily.BIG_CANNON, AirProjectileRecipes.SOLID_SHOT, "SOLID_SHOT");
      register(registry, "ap_shot", "AP Shot", AirWeaponRole.CANNON, AirWeaponFamily.BIG_CANNON, AirProjectileRecipes.AP_SHOT, "AP_SHOT");
      register(
         registry,
         "extended_ap_shot",
         "Extended AP Shot",
         AirWeaponRole.DUAL_CANNON,
         AirWeaponFamily.DUAL_CANNON,
         AirProjectileRecipes.EXTENDED_AP_SHOT,
         "E_AP"
      );
      register(
         registry, "normal_ap_shell", "Normal AP Shell", AirWeaponRole.DUAL_CANNON, AirWeaponFamily.DUAL_CANNON, AirProjectileRecipes.NORMAL_AP_SHELL, "N_AP"
      );
      register(
         registry, "normal_ap_shot", "Normal AP Shot", AirWeaponRole.DUAL_CANNON, AirWeaponFamily.DUAL_CANNON, AirProjectileRecipes.NORMAL_AP_SHOT, "N_AP_SHOT"
      );
      register(
         registry, "normal_he_shell", "Normal HE Shell", AirWeaponRole.DUAL_CANNON, AirWeaponFamily.DUAL_CANNON, AirProjectileRecipes.NORMAL_HE_SHELL, "N_HE"
      );
      register(
         registry,
         "normal_sap_shell",
         "Normal SAP Shell",
         AirWeaponRole.DUAL_CANNON,
         AirWeaponFamily.DUAL_CANNON,
         AirProjectileRecipes.NORMAL_SAP_SHELL,
         "N_SAP"
      );
      return registry;
   }

   @NotNull
   private static AirWeaponDefinition register(
      @NotNull AirWeaponDefinitionRegistry registry,
      @NotNull String id,
      @NotNull String displayName,
      @NotNull AirWeaponRole role,
      @NotNull AirWeaponFamily family,
      @NotNull AirProjectileRecipe recipe,
      String... aliases
   ) {
      return registry.register(new AirWeaponDefinition(id, displayName, role, family, recipe, AirWeaponMountDefaults.standard(), "builtin", id), aliases);
   }
}
