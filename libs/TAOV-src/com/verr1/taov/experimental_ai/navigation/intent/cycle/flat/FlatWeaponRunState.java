package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import org.jetbrains.annotations.NotNull;

public record FlatWeaponRunState(
   AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot, FlatWeaponRunState.Phase phase, long phaseStartedTick
) implements AirIntentState {
   public FlatWeaponRunState(
      AirServiceSlot terrainSlot, AirServiceSlot avoidanceSlot, AirServiceSlot projectileSlot, FlatWeaponRunState.Phase phase, long phaseStartedTick
   ) {
      terrainSlot = terrainSlot == null ? AirServiceSlot.of("missing:terrain") : terrainSlot;
      avoidanceSlot = avoidanceSlot == null ? AirServiceSlot.of("missing:avoidance") : avoidanceSlot;
      projectileSlot = projectileSlot == null ? AirServiceSlot.of("missing:projectile") : projectileSlot;
      phase = phase == null ? FlatWeaponRunState.Phase.COMMIT : phase;
      this.terrainSlot = terrainSlot;
      this.avoidanceSlot = avoidanceSlot;
      this.projectileSlot = projectileSlot;
      this.phase = phase;
      this.phaseStartedTick = phaseStartedTick;
   }

   @NotNull
   @Override
   public String debugSummary() {
      return this.phase.name().toLowerCase();
   }

   public static enum Phase {
      COMMIT;
   }
}
