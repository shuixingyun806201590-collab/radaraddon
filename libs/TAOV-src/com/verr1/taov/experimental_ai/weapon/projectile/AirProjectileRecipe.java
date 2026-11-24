package com.verr1.taov.experimental_ai.weapon.projectile;

import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountContext;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;

public interface AirProjectileRecipe {
   @NotNull
   String id();

   @NotNull
   Object property();

   boolean supports(@NotNull AirWeaponMountContext var1);

   @NotNull
   Projectile create(@NotNull AirWeaponMountContext var1);
}
