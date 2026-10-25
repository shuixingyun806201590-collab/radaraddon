package com.verr1.taov.experimental_naval.weapon.mount;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record NavalBatteryMountSnapshot(
   Vector3d positionInShip,
   Vector3d forwardInShip,
   Vector3d upInShip,
   double currentYawRad,
   double currentPitchRad,
   double minYawRad,
   double maxYawRad,
   double minPitchRad,
   double maxPitchRad,
   double maxYawRateRadPerTick,
   double maxPitchRateRadPerTick
) {
   public NavalBatteryMountSnapshot(
      Vector3d positionInShip,
      Vector3d forwardInShip,
      Vector3d upInShip,
      double currentYawRad,
      double currentPitchRad,
      double minYawRad,
      double maxYawRad,
      double minPitchRad,
      double maxPitchRad,
      double maxYawRateRadPerTick,
      double maxPitchRateRadPerTick
   ) {
      positionInShip = copy(positionInShip);
      forwardInShip = normalizeOrDefault(forwardInShip, new Vector3d(0.0, 0.0, 1.0));
      upInShip = normalizeOrDefault(upInShip, new Vector3d(0.0, 1.0, 0.0));
      maxYawRateRadPerTick = Math.max(0.0, maxYawRateRadPerTick);
      maxPitchRateRadPerTick = Math.max(0.0, maxPitchRateRadPerTick);
      if (maxYawRad < minYawRad) {
         double swap = minYawRad;
         minYawRad = maxYawRad;
         maxYawRad = swap;
      }

      if (maxPitchRad < minPitchRad) {
         double swap = minPitchRad;
         minPitchRad = maxPitchRad;
         maxPitchRad = swap;
      }

      this.positionInShip = positionInShip;
      this.forwardInShip = forwardInShip;
      this.upInShip = upInShip;
      this.currentYawRad = currentYawRad;
      this.currentPitchRad = currentPitchRad;
      this.minYawRad = minYawRad;
      this.maxYawRad = maxYawRad;
      this.minPitchRad = minPitchRad;
      this.maxPitchRad = maxPitchRad;
      this.maxYawRateRadPerTick = maxYawRateRadPerTick;
      this.maxPitchRateRadPerTick = maxPitchRateRadPerTick;
   }

   public boolean withinArc(double yawRad, double pitchRad) {
      return yawRad >= this.minYawRad && yawRad <= this.maxYawRad && pitchRad >= this.minPitchRad && pitchRad <= this.maxPitchRad;
   }

   @NotNull
   private static Vector3d copy(@Nullable Vector3dc value) {
      return value == null ? new Vector3d() : new Vector3d(value);
   }

   @NotNull
   private static Vector3d normalizeOrDefault(@Nullable Vector3dc value, @NotNull Vector3d fallback) {
      if (value != null) {
         Vector3d copy = new Vector3d(value);
         if (copy.lengthSquared() >= 1.0E-8) {
            return copy.normalize();
         }
      }

      return new Vector3d(fallback);
   }
}
