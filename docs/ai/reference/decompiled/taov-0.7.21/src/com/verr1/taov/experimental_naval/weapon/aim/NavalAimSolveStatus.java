package com.verr1.taov.experimental_naval.weapon.aim;

public enum NavalAimSolveStatus {
   VALID,
   APPROXIMATE,
   NO_SOLUTION,
   INVALID;

   public boolean isUsable() {
      return this == VALID || this == APPROXIMATE;
   }
}
