package com.verr1.taov.foundation.ai.context.weapon;

public class AIWeaponManagerTypes<T extends IAIWeapon> {
   private final Class<T> weaponType;

   public AIWeaponManagerTypes(Class<T> weaponType) {
      this.weaponType = weaponType;
   }

   Class<T> getWeaponType() {
      return this.weaponType;
   }
}
