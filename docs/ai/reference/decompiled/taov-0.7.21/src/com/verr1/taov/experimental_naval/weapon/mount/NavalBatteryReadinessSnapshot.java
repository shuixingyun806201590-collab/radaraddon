package com.verr1.taov.experimental_naval.weapon.mount;

public record NavalBatteryReadinessSnapshot(int remain, int maxRemain, int cooldownTicks, int fireCooldownTicks, int reloadCooldownTicks, boolean available) {
   public NavalBatteryReadinessSnapshot(int remain, int maxRemain, int cooldownTicks, int fireCooldownTicks, int reloadCooldownTicks, boolean available) {
      remain = Math.max(0, remain);
      maxRemain = Math.max(0, maxRemain);
      cooldownTicks = Math.max(0, cooldownTicks);
      fireCooldownTicks = Math.max(0, fireCooldownTicks);
      reloadCooldownTicks = Math.max(0, reloadCooldownTicks);
      available = available && maxRemain > 0;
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

   public NavalBatteryReadinessStage stage() {
      if (!this.available && this.maxRemain > 0) {
         return NavalBatteryReadinessStage.DISABLED;
      } else if (this.maxRemain <= 0) {
         return NavalBatteryReadinessStage.UNAVAILABLE;
      } else if (this.isReadyToFire()) {
         return NavalBatteryReadinessStage.READY;
      } else if (this.remain <= 0 && this.reloadCooldownTicks > 0) {
         return NavalBatteryReadinessStage.RELOADING;
      } else if (this.cooldownTicks > 0 && this.remain > 0) {
         return NavalBatteryReadinessStage.CYCLING;
      } else {
         return this.remain <= 0 ? NavalBatteryReadinessStage.DEPLETED : NavalBatteryReadinessStage.UNAVAILABLE;
      }
   }
}
