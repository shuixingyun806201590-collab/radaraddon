package com.verr1.taov.experimental_ai.weapon.mount;

import com.verr1.taov.experimental_ai.weapon.AirWeaponMountSnapshot;
import com.verr1.taov.experimental_ai.weapon.AirWeaponReadinessSnapshot;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface AirWeaponMountContext {
   @NotNull
   AirWeaponDefinition definition();

   @NotNull
   AirWeaponMountConfig config();

   @NotNull
   AirWeaponMountState state();

   @NotNull
   AirWeaponMountSnapshot mount();

   @NotNull
   ServerLevel level();

   @NotNull
   AirWeaponFirePolicy firePolicy();

   @Nullable
   <T> T delegate(Class<T> var1);

   @NotNull
   default AirWeaponReadinessSnapshot readiness() {
      return this.firePolicy().snapshot(this.config(), this.state());
   }
}
