package com.verr1.taov.blocks.ai_air;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import java.util.Objects;

public record WeaponEntry(IAIWeapon weapon, WorldBlockPos key) {
   @Override
   public boolean equals(Object o) {
      if (o != null && this.getClass() == o.getClass()) {
         WeaponEntry that = (WeaponEntry)o;
         return Objects.equals(this.key, that.key);
      } else {
         return false;
      }
   }

   @Override
   public int hashCode() {
      return Objects.hashCode(this.key);
   }
}
