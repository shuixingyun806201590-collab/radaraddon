package com.verr1.taov.blocks.ai_air_weapon;

import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;

public interface ProjectileProcessor<T extends Projectile> {
   @NotNull
   T modify(AIWeaponBlockEntity var1, T var2);

   static <T extends Projectile> ProjectileProcessor.GenericProcessor wrap(Class<T> clazz, ProjectileProcessor<T> processor) {
      return (delegate, projectileFactory) -> {
         if (clazz.isInstance(projectileFactory)) {
            return processor.modify(delegate, clazz.cast(projectileFactory));
         } else {
            throw new IllegalArgumentException("Invalid projectile type: " + projectileFactory.getClass().getName());
         }
      };
   }

   public interface GenericProcessor extends ProjectileProcessor<Projectile> {
   }
}
