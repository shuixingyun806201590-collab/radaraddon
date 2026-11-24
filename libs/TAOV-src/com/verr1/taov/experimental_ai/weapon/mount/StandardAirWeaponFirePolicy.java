package com.verr1.taov.experimental_ai.weapon.mount;

import com.verr1.taov.experimental_ai.weapon.AirWeaponReadinessSnapshot;
import org.jetbrains.annotations.NotNull;

public class StandardAirWeaponFirePolicy implements AirWeaponFirePolicy {
   @NotNull
   @Override
   public AirWeaponReadinessSnapshot snapshot(@NotNull AirWeaponMountConfig config, @NotNull AirWeaponMountState state) {
      boolean available = this.canFire(config, state);
      return new AirWeaponReadinessSnapshot(
         state.remain(), config.maxRemain(), state.cooldownTicks(), config.fireCooldownTicks(), config.reloadCooldownTicks(), available
      );
   }

   @Override
   public boolean canFire(@NotNull AirWeaponMountConfig config, @NotNull AirWeaponMountState state) {
      return config.maxRemain() > 0 && state.remain() > 0 && state.cooldownTicks() <= 0;
   }

   @NotNull
   @Override
   public AirWeaponMountState onFire(@NotNull AirWeaponMountConfig config, @NotNull AirWeaponMountState state) {
      if (!this.canFire(config, state)) {
         return state;
      } else {
         int remain = Math.max(0, state.remain() - 1);
         int cooldown = remain > 0 ? config.fireCooldownTicks() : config.reloadCooldownTicks();
         return new AirWeaponMountState(remain, cooldown, state.powered());
      }
   }

   @NotNull
   @Override
   public AirWeaponMountState tick(@NotNull AirWeaponMountConfig config, @NotNull AirWeaponMountState state) {
      if (state.cooldownTicks() <= 0) {
         return state.withCooldownTicks(0);
      } else {
         int nextCooldown = Math.max(0, state.cooldownTicks() - 1);
         return nextCooldown == 0 && state.remain() <= 0
            ? new AirWeaponMountState(config.maxRemain(), 0, state.powered())
            : state.withCooldownTicks(nextCooldown);
      }
   }
}
