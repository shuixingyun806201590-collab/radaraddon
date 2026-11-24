package com.verr1.taov.experimental_ai.weapon.mount;

public record AirWeaponMountDefaults(
   double muzzleVelocity,
   boolean addShipVelocity,
   boolean addShipAngularVelocity,
   double spread,
   boolean noGravity,
   int lifeTime,
   int maxRemain,
   int fireCooldownTicks,
   int reloadCooldownTicks
) {
   public AirWeaponMountDefaults(
      double muzzleVelocity,
      boolean addShipVelocity,
      boolean addShipAngularVelocity,
      double spread,
      boolean noGravity,
      int lifeTime,
      int maxRemain,
      int fireCooldownTicks,
      int reloadCooldownTicks
   ) {
      muzzleVelocity = Math.max(0.0, muzzleVelocity);
      spread = Math.max(0.0, spread);
      lifeTime = Math.max(0, lifeTime);
      maxRemain = Math.max(0, maxRemain);
      fireCooldownTicks = Math.max(0, fireCooldownTicks);
      reloadCooldownTicks = Math.max(0, reloadCooldownTicks);
      this.muzzleVelocity = muzzleVelocity;
      this.addShipVelocity = addShipVelocity;
      this.addShipAngularVelocity = addShipAngularVelocity;
      this.spread = spread;
      this.noGravity = noGravity;
      this.lifeTime = lifeTime;
      this.maxRemain = maxRemain;
      this.fireCooldownTicks = fireCooldownTicks;
      this.reloadCooldownTicks = reloadCooldownTicks;
   }

   public static AirWeaponMountDefaults standard() {
      return new AirWeaponMountDefaults(1.0, true, true, 0.0, false, 200, 10, 1, 100);
   }
}
