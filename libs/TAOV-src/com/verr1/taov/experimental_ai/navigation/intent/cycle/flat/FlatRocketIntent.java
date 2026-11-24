package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import org.jetbrains.annotations.NotNull;

public final class FlatRocketIntent extends AbstractFlatImpactWeaponIntent<FlatRocketIntentConfig> {
   public FlatRocketIntent(String targetKey, FlatRocketIntentConfig config) {
      super(targetKey, config == null ? new FlatRocketIntentConfig() : config);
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
      return AirWeaponRole.ROCKET;
   }

   @NotNull
   @Override
   protected String debugScope() {
      return "rocket";
   }
}
