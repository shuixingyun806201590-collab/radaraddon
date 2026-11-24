package com.verr1.taov.experimental_ai.weapon;

public record AirWeaponReadinessSnapshot(int remain, int maxRemain, int cooldownTicks, int fireCooldownTicks, int reloadCooldownTicks, boolean available) {
   public AirWeaponReadinessSnapshot(int remain, int maxRemain, int cooldownTicks, int fireCooldownTicks, int reloadCooldownTicks, boolean available) {
      remain = Math.max(0, remain);
      maxRemain = Math.max(0, maxRemain);
      cooldownTicks = Math.max(0, cooldownTicks);
      fireCooldownTicks = Math.max(0, fireCooldownTicks);
      reloadCooldownTicks = Math.max(0, reloadCooldownTicks);
      available = available && remain > 0 && cooldownTicks <= 0;
      this.remain = remain;
      this.maxRemain = maxRemain;
      this.cooldownTicks = cooldownTicks;
      this.fireCooldownTicks = fireCooldownTicks;
      this.reloadCooldownTicks = reloadCooldownTicks;
      this.available = available;
   }

   public boolean isReadyToFire() {
      return this.available && this.remain > 0 && this.cooldownTicks <= 0;
   }

   public AirWeaponReadinessStage stage() {
      if (this.maxRemain <= 0) {
         return AirWeaponReadinessStage.UNAVAILABLE;
      } else if (this.isReadyToFire()) {
         return AirWeaponReadinessStage.READY;
      } else if (this.remain <= 0 && this.cooldownTicks > 0) {
         return AirWeaponReadinessStage.RELOADING;
      } else if (this.cooldownTicks > 0 && this.remain > 0) {
         return AirWeaponReadinessStage.CYCLING;
      } else {
         return this.remain <= 0 ? AirWeaponReadinessStage.DEPLETED : AirWeaponReadinessStage.UNAVAILABLE;
      }
   }
}
