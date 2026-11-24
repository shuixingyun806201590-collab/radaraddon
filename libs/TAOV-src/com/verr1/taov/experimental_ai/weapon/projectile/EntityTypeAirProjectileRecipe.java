package com.verr1.taov.experimental_ai.weapon.projectile;

import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;
import rbasamoyai.createbigcannons.munitions.config.EntityPropertiesTypeHandler;

public record EntityTypeAirProjectileRecipe<T extends Projectile>(
   String id, EntityType<T> type, EntityPropertiesTypeHandler<?> propertyHandler, AirProjectileProcessor.GenericProcessor processor
) implements AirProjectileRecipe {
   public EntityTypeAirProjectileRecipe(
      String id, EntityType<T> type, EntityPropertiesTypeHandler<?> propertyHandler, AirProjectileProcessor.GenericProcessor processor
   ) {
      if (id == null || id.isBlank()) {
         throw new IllegalArgumentException("id cannot be blank");
      } else if (type == null) {
         throw new IllegalArgumentException("type cannot be null");
      } else if (propertyHandler == null) {
         throw new IllegalArgumentException("propertyHandler cannot be null");
      } else if (processor == null) {
         throw new IllegalArgumentException("processor cannot be null");
      } else {
         this.id = id;
         this.type = type;
         this.propertyHandler = propertyHandler;
         this.processor = processor;
      }
   }

   @NotNull
   @Override
   public Object property() {
      return this.propertyHandler.getPropertiesOf(this.type);
   }

   @Override
   public boolean supports(@NotNull AirWeaponMountContext context) {
      return true;
   }

   @NotNull
   @Override
   public Projectile create(@NotNull AirWeaponMountContext context) {
      T projectile = (T)this.type.m_20615_(context.level());
      if (projectile == null) {
         throw new IllegalStateException("Unable to create projectile for recipe " + this.id);
      } else {
         return this.processor.modify(context, projectile);
      }
   }
}
