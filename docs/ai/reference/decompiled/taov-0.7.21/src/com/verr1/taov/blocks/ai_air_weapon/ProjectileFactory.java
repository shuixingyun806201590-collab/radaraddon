package com.verr1.taov.blocks.ai_air_weapon;

import com.cainiao1053.cbcmoreshells.CBCMSEntityTypes;
import com.cainiao1053.cbcmoreshells.index.CBCMSMunitionPropertiesHandlers;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.extended_ap_shot.ExtendedAPShotProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.normal_ap_shell.NormalAPShellProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.normal_ap_shot.NormalAPShotProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.normal_he_shell.NormalHEShellProjectile;
import com.cainiao1053.cbcmoreshells.munitions.dual_cannon.normal_sap_shell.NormalSAPShellProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_bomb.APHEBombProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_bouncing_bomb.APHEBouncingBombProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.aphe_rocket.APHERocketProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_bomb.HEBombProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_bouncing_bomb.HEBouncingBombProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.he_rocket.HERocketProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.racked_torpedo.RackedTorpedoProjectile;
import java.util.function.BiFunction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import rbasamoyai.createbigcannons.index.CBCEntityTypes;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.autocannon.ap_round.APAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shell.APShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ap_shot.APShotProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.he_shell.HEShellProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.solid_shot.SolidShotProjectile;
import rbasamoyai.createbigcannons.munitions.config.EntityPropertiesTypeHandler;

public interface ProjectileFactory<T extends Projectile> {
   ProjectileFactory<APHERocketProjectile> MS_APHE_ROCKET = of((EntityType<T>)CBCMSEntityTypes.APHE_ROCKET.get(), CBCMSMunitionPropertiesHandlers.RACKED_ROCKET);
   ProjectileFactory<HERocketProjectile> MS_HE_ROCKET = of((EntityType<T>)CBCMSEntityTypes.HE_ROCKET.get(), CBCMSMunitionPropertiesHandlers.RACKED_ROCKET);
   ProjectileFactory<HEBombProjectile> MS_HE_BOMB = of((EntityType<T>)CBCMSEntityTypes.HE_BOMB.get(), CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE);
   ProjectileFactory<APHEBombProjectile> MS_APHE_BOMB = of((EntityType<T>)CBCMSEntityTypes.APHE_BOMB.get(), CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE);
   ProjectileFactory<FlakAutocannonProjectile> FLAK_AA = of((EntityType<T>)CBCEntityTypes.FLAK_AUTOCANNON.get(), CBCMunitionPropertiesHandlers.FLAK_AUTOCANNON);
   ProjectileFactory<APAutocannonProjectile> AP_AA = of(
      (EntityType<T>)CBCEntityTypes.AP_AUTOCANNON.get(), CBCMunitionPropertiesHandlers.INERT_AUTOCANNON_PROJECTILE
   );
   ProjectileFactory<RackedTorpedoProjectile> TORPEDO = of((EntityType<T>)CBCMSEntityTypes.RACKED_TORPEDO.get(), CBCMSMunitionPropertiesHandlers.RACKED_TORPEDO);
   ProjectileFactory<HEBouncingBombProjectile> HE_BOUNCER = of(
      (EntityType<T>)CBCMSEntityTypes.HE_BOUNCING_BOMB.get(), CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE
   );
   ProjectileFactory<APHEBouncingBombProjectile> APHE_BOUNCER = of(
      (EntityType<T>)CBCMSEntityTypes.APHE_BOUNCING_BOMB.get(), CBCMSMunitionPropertiesHandlers.RACKED_PROJECTILE
   );
   ProjectileFactory<APShellProjectile> CBC_AP_SHELL = of(
      (EntityType<T>)CBCEntityTypes.AP_SHELL.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
   );
   ProjectileFactory<HEShellProjectile> CBC_HE_SHELL = of(
      (EntityType<T>)CBCEntityTypes.HE_SHELL.get(), CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
   );
   ProjectileFactory<SolidShotProjectile> CBC_SOLID_SHOT = of(
      (EntityType<T>)CBCEntityTypes.SHOT.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE
   );
   ProjectileFactory<APShotProjectile> CBC_AP_SHOT = of((EntityType<T>)CBCEntityTypes.AP_SHOT.get(), CBCMunitionPropertiesHandlers.INERT_BIG_CANNON_PROJECTILE);
   ProjectileFactory<ExtendedAPShotProjectile> CBCMS_E_AP = of(
      (EntityType<T>)CBCMSEntityTypes.EXTENDED_AP_SHOT.get(), CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   ProjectileFactory<NormalAPShellProjectile> CBCMS_N_AP = of(
      (EntityType<T>)CBCMSEntityTypes.NORMAL_AP_SHELL.get(), CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   ProjectileFactory<NormalAPShotProjectile> CBCMS_N_AP_SHOT = of(
      (EntityType<T>)CBCMSEntityTypes.NORMAL_AP_SHOT.get(), CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   ProjectileFactory<NormalHEShellProjectile> CBCMS_N_HE = of(
      (EntityType<T>)CBCMSEntityTypes.NORMAL_HE_SHELL.get(), CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );
   ProjectileFactory<NormalSAPShellProjectile> CBCMS_N_SAP = of(
      (EntityType<T>)CBCMSEntityTypes.NORMAL_SAP_SHELL.get(), CBCMSMunitionPropertiesHandlers.DUAL_CANNON_PROPERTIES
   );

   T create(AIWeaponBlockEntity var1);

   Object property();

   default ProjectileFactory<T> andThen(final BiFunction<AIWeaponBlockEntity, T, T> after) {
      return new ProjectileFactory<T>() {
         @Override
         public T create(AIWeaponBlockEntity context) {
            return after.apply(context, (T)ProjectileFactory.this.create(context));
         }

         @Override
         public Object property() {
            return ProjectileFactory.this.property();
         }
      };
   }

   static <T extends Projectile> ProjectileFactory<T> of(final EntityType<T> type, final EntityPropertiesTypeHandler<?> handler) {
      return new ProjectileFactory<T>() {
         @Override
         public T create(AIWeaponBlockEntity context) {
            return (T)type.m_20615_(context.level());
         }

         @Override
         public Object property() {
            return handler.getPropertiesOf(type);
         }
      };
   }
}
