package com.verr1.taov.experimental_ai.weapon.mount;

public record AirWeaponMountState(int remain, int cooldownTicks, boolean powered) {
   public AirWeaponMountState(int remain, int cooldownTicks, boolean powered) {
      remain = Math.max(0, remain);
      cooldownTicks = Math.max(0, cooldownTicks);
      this.remain = remain;
      this.cooldownTicks = cooldownTicks;
      this.powered = powered;
   }

   public static AirWeaponMountState ready(AirWeaponMountConfig config) {
      return new AirWeaponMountState(config == null ? 0 : config.maxRemain(), 0, false);
   }

   public AirWeaponMountState withRemain(int value) {
      return new AirWeaponMountState(value, this.cooldownTicks, this.powered);
   }

   public AirWeaponMountState withCooldownTicks(int value) {
      return new AirWeaponMountState(this.remain, value, this.powered);
   }

   public AirWeaponMountState withPowered(boolean value) {
      return new AirWeaponMountState(this.remain, this.cooldownTicks, value);
   }
}
