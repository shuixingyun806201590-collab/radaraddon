package com.verr1.taov.experimental_ai.weapon.legacy;

import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.blocks.ai_air_weapon.ProjectileFactory;
import com.verr1.taov.blocks.ai_air_weapon.ProjectileProcessor;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import com.verr1.taov.experimental_ai.weapon.projectile.AirProjectileRecipe;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;

public record LegacyAirProjectileRecipe(String id, ProjectileFactory<? extends Projectile> factory, ProjectileProcessor.GenericProcessor processor)
   implements AirProjectileRecipe {
   public LegacyAirProjectileRecipe(String id, ProjectileFactory<? extends Projectile> factory, ProjectileProcessor.GenericProcessor processor) {
      if (id == null || id.isBlank()) {
         throw new IllegalArgumentException("id cannot be blank");
      } else if (factory == null) {
         throw new IllegalArgumentException("factory cannot be null");
      } else if (processor == null) {
         throw new IllegalArgumentException("processor cannot be null");
      } else {
         this.id = id;
         this.factory = factory;
         this.processor = processor;
      }
   }

   @NotNull
   @Override
   public Object property() {
      return this.factory.property();
   }

   @Override
   public boolean supports(@NotNull AirWeaponMountContext context) {
      return context.delegate(AIWeaponBlockEntity.class) != null;
   }

   @NotNull
   @Override
   public Projectile create(@NotNull AirWeaponMountContext context) {
      AIWeaponBlockEntity delegate = context.delegate(AIWeaponBlockEntity.class);
      if (delegate == null) {
         throw new IllegalStateException("Legacy projectile recipe requires AIWeaponBlockEntity delegate");
      } else {
         Projectile projectile = this.factory.create(delegate);
         return this.processor.modify(delegate, projectile);
      }
   }
}
