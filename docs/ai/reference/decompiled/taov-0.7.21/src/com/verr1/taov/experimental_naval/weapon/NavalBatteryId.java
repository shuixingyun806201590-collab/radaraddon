package com.verr1.taov.experimental_naval.weapon;

import org.jetbrains.annotations.NotNull;

public record NavalBatteryId(long shipId, String slotKey) {
   public NavalBatteryId(long shipId, String slotKey) {
      slotKey = slotKey != null && !slotKey.isBlank() ? slotKey : "unnamed_battery";
      this.shipId = shipId;
      this.slotKey = slotKey;
   }

   @NotNull
   public static NavalBatteryId of(long shipId, String slotKey) {
      return new NavalBatteryId(shipId, slotKey);
   }

   @NotNull
   public String asKey() {
      return this.shipId + ":" + this.slotKey;
   }

   @NotNull
   @Override
   public String toString() {
      return this.asKey();
   }
}
