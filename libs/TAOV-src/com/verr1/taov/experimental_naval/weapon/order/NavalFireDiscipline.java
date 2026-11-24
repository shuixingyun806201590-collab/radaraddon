package com.verr1.taov.experimental_naval.weapon.order;

public enum NavalFireDiscipline {
   HOLD_FIRE,
   MANUAL_RELEASE,
   OPPORTUNISTIC,
   SUSTAINED,
   SALVO_SYNC;

   public boolean allowsAutonomousRelease() {
      return this == OPPORTUNISTIC || this == SUSTAINED || this == SALVO_SYNC;
   }

   public boolean holdsFire() {
      return this == HOLD_FIRE;
   }
}
