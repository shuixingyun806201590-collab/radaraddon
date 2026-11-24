package com.verr1.taov.experimental_ai.weapon.projectile;

import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;

public interface AirProjectileProcessor<T extends Projectile> {
   @NotNull
   T modify(@NotNull AirWeaponMountContext var1, @NotNull T var2);

   @NotNull
   static <T extends Projectile> AirProjectileProcessor.GenericProcessor wrap(@NotNull Class<T> clazz, @NotNull AirProjectileProcessor<T> processor) {
      return (context, projectile) -> {
         if (!clazz.isInstance(projectile)) {
            throw new IllegalArgumentException("Invalid projectile type: " + projectile.getClass().getName());
         } else {
            return processor.modify(context, clazz.cast(projectile));
         }
      };
   }

   public interface GenericProcessor extends AirProjectileProcessor<Projectile> {
   }
}
