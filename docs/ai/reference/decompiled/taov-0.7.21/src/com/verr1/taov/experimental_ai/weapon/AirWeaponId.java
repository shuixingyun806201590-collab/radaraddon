package com.verr1.taov.experimental_ai.weapon;

public record AirWeaponId(String value) {
   public AirWeaponId(String value) {
      value = value == null ? "" : value.trim();
      this.value = value;
   }

   @Override
   public String toString() {
      return this.value;
   }
}
