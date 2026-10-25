package com.verr1.taov.experimental_ai.navigation.intent.cycle.dive;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import org.jetbrains.annotations.NotNull;

public record DiveWeaponRunState(
   AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot, DiveWeaponRunState.Phase phase, long phaseStartedTick
) implements AirIntentState {
   public DiveWeaponRunState(
      AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot, DiveWeaponRunState.Phase phase, long phaseStartedTick
   ) {
      terrainSlot = terrainSlot == null ? AirServiceSlot.of("missing:terrain") : terrainSlot;
      avoidanceSlot = avoidanceSlot == null ? AirServiceSlot.of("missing:avoidance") : avoidanceSlot;
      projectileSlot = projectileSlot == null ? AirServiceSlot.of("missing:projectile") : projectileSlot;
      phase = phase == null ? DiveWeaponRunState.Phase.COMMIT : phase;
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.phase = phase;
      this.phaseStartedTick = phaseStartedTick;
   }

   @NotNull
   public DiveWeaponRunState transitionTo(@NotNull DiveWeaponRunState.Phase nextPhase, long gameTick) {
      return nextPhase == this.phase ? this : new DiveWeaponRunState(this.terrainSlot, this.avoidanceSlot, this.projectileSlot, nextPhase, gameTick);
   }

   @NotNull
   @Override
   public String debugSummary() {
      return this.phase.name().toLowerCase();
   }

   public static enum Phase {
      COMMIT,
      PRE_DIVE,
      DIVE_FINALIZE;
   }
}
