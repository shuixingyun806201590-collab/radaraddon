package com.verr1.taov.experimental_ai.weapon;

public record AirLaunchEnvelope(double muzzleVelocity, double spread, boolean addShipVelocity, boolean addShipAngularVelocity) {
   public AirLaunchEnvelope(double muzzleVelocity, double spread, boolean addShipVelocity, boolean addShipAngularVelocity) {
      muzzleVelocity = Math.max(0.0, muzzleVelocity);
      spread = Math.max(0.0, spread);
      this.muzzleVelocity = muzzleVelocity;
      this.spread = spread;
      this.addShipVelocity = addShipVelocity;
      this.addShipAngularVelocity = addShipAngularVelocity;
   }
}
