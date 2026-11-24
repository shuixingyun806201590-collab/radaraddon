package com.verr1.taov.blocks.ai_air_weapon;

import com.verr1.taov.foundation.client.api.TaovDescriptive;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;

public enum AIWeaponEnum implements TaovDescriptive<AIWeaponEnum> {
   APHE_ROCKET(WeaponGroup.ROCKET, ProjectileFactory.MS_APHE_ROCKET),
   HE_ROCKET(WeaponGroup.ROCKET, ProjectileFactory.MS_HE_ROCKET),
   FLAK_AUTOCANNON(WeaponGroup.AUTOCANNON, ProjectileFactory.FLAK_AA),
   AP_AUTOCANNON(WeaponGroup.AUTOCANNON, ProjectileFactory.AP_AA),
   APHE_BOMB(WeaponGroup.BOMB, ProjectileFactory.MS_APHE_BOMB),
   HE_BOMB(WeaponGroup.BOMB, ProjectileFactory.MS_HE_BOMB),
   TORPEDO(WeaponGroup.TORPEDO, ProjectileFactory.TORPEDO),
   APHE_BOUNCER(WeaponGroup.BOUNCER, ProjectileFactory.APHE_BOUNCER),
   HE_BOUNCER(WeaponGroup.BOUNCER, ProjectileFactory.HE_BOUNCER),
   AP_SHELL(WeaponGroup.CANNON, ProjectileFactory.CBC_AP_SHELL),
   HE_SHELL(WeaponGroup.CANNON, ProjectileFactory.CBC_HE_SHELL),
   SOLID_SHOT(WeaponGroup.CANNON, ProjectileFactory.CBC_SOLID_SHOT),
   AP_SHOT(WeaponGroup.CANNON, ProjectileFactory.CBC_AP_SHOT),
   E_AP(WeaponGroup.DUAL_CANNON, ProjectileFactory.CBCMS_E_AP),
   N_AP(WeaponGroup.DUAL_CANNON, ProjectileFactory.CBCMS_N_AP),
   N_AP_SHOT(WeaponGroup.DUAL_CANNON, ProjectileFactory.CBCMS_N_AP_SHOT),
   N_HE(WeaponGroup.DUAL_CANNON, ProjectileFactory.CBCMS_N_HE),
   N_SAP(WeaponGroup.DUAL_CANNON, ProjectileFactory.CBCMS_N_SAP);

   private final WeaponGroup group;
   private final ProjectileFactory<? extends Projectile> factory;

   public ProjectileFactory<? extends Projectile> factory() {
      return this.factory;
   }

   private AIWeaponEnum(WeaponGroup group, ProjectileFactory<? extends Projectile> factory) {
      this.group = group;
      this.factory = factory;
   }

   public WeaponGroup group() {
      return this.group;
   }

   public AIWeaponEnum self() {
      return this;
   }

   @NotNull
   @Override
   public Component asComponent() {
      return Component.m_237113_(this.name());
   }

   public Class<AIWeaponEnum> clazz() {
      return AIWeaponEnum.class;
   }
}
