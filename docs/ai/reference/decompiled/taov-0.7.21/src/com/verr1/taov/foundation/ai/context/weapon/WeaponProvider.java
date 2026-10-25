package com.verr1.taov.foundation.ai.context.weapon;

public interface WeaponProvider {
   <T extends IAIWeapon> T get(Class<T> var1);
}
