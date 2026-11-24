package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import org.jetbrains.annotations.NotNull;

public final class FlatBombIntent extends AbstractFlatImpactWeaponIntent<FlatBombIntentConfig> {
   public FlatBombIntent(String targetKey, FlatBombIntentConfig config) {
      super(targetKey, config == null ? new FlatBombIntentConfig() : config);
   }

   @NotNull
   @Override
   public String intentKey() {
      return this.typeId() + ":" + this.targetKey;
   }

   @NotNull
   @Override
   public String debugSummary(AirIntentState currentState) {
      return "target=" + this.targetKey + ", state=" + currentState.debugSummary();
   }

   @NotNull
   @Override
   protected AirWeaponRole weaponRole() {
      return AirWeaponRole.BOMB;
   }

   @NotNull
   @Override
   protected String debugScope() {
      return "bomb";
   }
}
